// Sign the final APKs before updates.mjs computes the public sizes and hashes.
import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { X509Certificate } from 'node:crypto'
import { existsSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

const expectedSigner = '12fdcbd25d5135107d9bafbed8cf04cf80f9084bf65f08d4e68e08561fa8db51'
const tools = join(process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT, 'build-tools')
const signer = readdirSync(tools)
  .filter(version => /^\d+\.\d+\.\d+$/.test(version))
  .sort((a, b) => b.localeCompare(a, 'en', { numeric: true }))
  .map(version => join(tools, version, 'lib', 'apksigner.jar'))
  .find(file => existsSync(file))
assert.ok(signer, 'Android Build Tools with apksigner are required')
assert.ok(process.env.HGTV_KEYSTORE_BASE64 && process.env.HGTV_KEYSTORE_PASSWORD,
  'HGTV signing secrets are required. Refusing to publish temporary signatures.')

const temp = mkdtempSync(join(tmpdir(), 'hgtv-sign-'))
try {
  const key = join(temp, 'signing.p12')
  writeFileSync(key, Buffer.from(process.env.HGTV_KEYSTORE_BASE64, 'base64'), { mode: 0o600 })
  delete process.env.HGTV_KEYSTORE_BASE64
  for (const flavor of ['phone', 'tv']) {
    const dir = join('android/app/build/outputs/apk', flavor, 'release')
    const meta = JSON.parse(readFileSync(join(dir, 'output-metadata.json'), 'utf8'))
    assert.equal(meta.variantName, flavor + 'Release')
    assert.equal(meta.elements.length, 1)
    const apk = join(dir, meta.elements[0].outputFile)
    execFileSync('java', ['-jar', signer, 'sign', '--ks', key, '--ks-key-alias', 'hgtv',
      '--ks-pass', 'env:HGTV_KEYSTORE_PASSWORD', '--key-pass', 'env:HGTV_KEYSTORE_PASSWORD',
      '--v4-signing-enabled', 'false', apk])
    const report = execFileSync('java', ['-jar', signer, 'verify', '--print-certs-pem', apk], { encoding: 'utf8' })
    // Human-readable signer labels vary between Android Build Tools versions.
    const certificates = report.match(/-----BEGIN CERTIFICATE-----[\s\S]*?-----END CERTIFICATE-----/g) ?? []
    const digests = certificates.map(pem => new X509Certificate(pem).fingerprint256.replaceAll(':', '').toLowerCase())
    assert.deepEqual(digests, [expectedSigner], 'Unexpected APK signer')
    console.log(flavor + ' signing certificate verified')
  }
} finally {
  rmSync(temp, { recursive: true, force: true })
}
