// Check the same public URLs as the Android client, without a GitHub login.
import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { readFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'

const tag = process.argv[2] || 'latest'
const root = 'https://github.com/WLGH01/HGTV/releases/download/' + encodeURIComponent(tag) + '/'
const expected = JSON.parse(readFileSync('out/updates.json', 'utf8'))

async function verify(file, check) {
  for (let attempt = 1; ; attempt++) {
    try {
      const response = await fetch(root + file, {
        headers: { 'Cache-Control': 'no-cache' }, signal: AbortSignal.timeout(60000)
      })
      assert.equal(response.status, 200, file + ' HTTP ' + response.status)
      await check(response)
      console.log('Public download verified: ' + file)
      return
    } catch (error) {
      if (attempt >= 5) throw error
      console.warn(file + ' is not ready, retrying')
      await delay(attempt * 3000)
    }
  }
}

await verify('updates.json', async response => assert.deepEqual(await response.json(), expected))
for (const [name, asset] of Object.entries(expected.assets)) {
  assert.match(name, /^HGTV-(phone|tv)-(release|debug)\.apk$/)
  await verify(name, async response => {
    const bytes = new Uint8Array(await response.arrayBuffer())
    assert.equal(bytes.length, asset.size)
    assert.equal(createHash('sha256').update(bytes).digest('hex'), asset.sha256)
  })
}
