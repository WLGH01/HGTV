import { test } from 'node:test'
import assert from 'node:assert/strict'
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { execFileSync } from 'node:child_process'
import { runInNewContext } from 'node:vm'
import { createHash } from 'node:crypto'

test('release metadata and Worker update API', async t => {
  const cwd = mkdtempSync(join(process.cwd(), 'hgtv-test-'))
  t.after(() => rmSync(cwd, { recursive: true, force: true }))
  mkdirSync(join(cwd, 'out'))
  for (const flavor of ['phone', 'tv']) {
    const dir = join(cwd, 'android/app/build/outputs/apk', flavor, 'release')
    mkdirSync(dir, { recursive: true })
    writeFileSync(join(dir, 'mock.apk'), flavor)
    writeFileSync(join(dir, 'output-metadata.json'), JSON.stringify({
      variantName: flavor + 'Release',
      applicationId: 'com.wlgh.hgtv' + (flavor === 'tv' ? '.tv' : ''),
      elements: [{ versionCode: 33, versionName: '2.3.0', outputFile: 'mock.apk' }]
    }))
  }
  execFileSync(process.execPath, [import.meta.dirname + '/updates.mjs'], { cwd })
  const manifest = JSON.parse(readFileSync(join(cwd, 'out/updates.json')))
  let respond, status = 200
  runInNewContext(readFileSync('web/worker/index.js', 'utf8'), {
    URL, Response, addEventListener: (_, fn) => { respond = fn },
    fetch: async () => Response.json(manifest, { status })
  })
  function get(path) {
    return new Promise(resolve => respond({
      request: new Request('https://example.org' + path), respondWith: resolve
    }))
  }
  assert.match(await (await get('/admin/updates')).text(), /应用更新/)
  const result = await (await get('/api/updates')).json()
  assert.equal(result.versionCode, 33)
  assert.equal(result.packages.length, 2)
  for (const pkg of result.packages) {
    assert.ok(pkg.url.endsWith('/HGTV-' + pkg.device + '-release.apk'))
    assert.equal(pkg.sha256, createHash('sha256').update(pkg.device).digest('hex'))
    assert.equal(pkg.size, pkg.device.length)
  }
  execFileSync(process.execPath, [import.meta.dirname + '/updates.mjs', '--legacy-aliases'], { cwd })
  const compat = JSON.parse(readFileSync(join(cwd, 'out/updates.json')))
  for (const flavor of ['phone', 'tv']) {
    const base = 'HGTV-' + flavor
    assert.deepEqual(compat.assets[base + '-debug.apk'], manifest.assets[base + '-release.apk'])
    assert.deepEqual(readFileSync(join(cwd, 'out', base + '-debug.apk')), readFileSync(join(cwd, 'out', base + '-release.apk')))
  }
  manifest.assets['HGTV-tv-release.apk'].sha256 = 'bad'
  assert.equal((await get('/api/updates')).status, 502)
  status = 404
  assert.match((await (await get('/api/updates')).json()).error, /尚未发布/)
})
