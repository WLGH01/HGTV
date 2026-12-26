import { readFileSync, writeFileSync } from 'node:fs'
import { createHash } from 'node:crypto'
import assert from 'node:assert/strict'

const assets = {}
let versionCode, versionName
for (const flavor of ['phone', 'tv']) {
  const dir = 'android/app/build/outputs/apk/' + flavor + '/release/'
  const meta = JSON.parse(readFileSync(dir + 'output-metadata.json', 'utf8'))
  assert.equal(meta.variantName, flavor + 'Release')
  assert.equal(meta.applicationId, 'com.wlgh.hgtv' + (flavor === 'tv' ? '.tv' : ''))
  assert.equal(meta.elements.length, 1)
  const apk = meta.elements[0]
  versionCode ??= apk.versionCode
  versionName ??= apk.versionName
  assert.ok(Number.isSafeInteger(versionCode) && versionCode > 0 && versionName)
  assert.equal(apk.versionCode, versionCode)
  assert.equal(apk.versionName, versionName)
  const bytes = readFileSync(dir + apk.outputFile)
  const metadata = { size: bytes.length, sha256: createHash('sha256').update(bytes).digest('hex') }
  // 2.3.0 写死了 -debug.apk。只在滚动发布中为同一份 Release 二进制保留旧文件名。
  const names = process.argv.includes('--legacy-aliases') ? ['release', 'debug'] : ['release']
  for (const suffix of names) {
    const name = 'HGTV-' + flavor + '-' + suffix + '.apk'
    writeFileSync('out/' + name, bytes)
    assets[name] = metadata
  }
}
writeFileSync('out/updates.json', JSON.stringify({ versionCode, versionName, assets }, null, 2))
