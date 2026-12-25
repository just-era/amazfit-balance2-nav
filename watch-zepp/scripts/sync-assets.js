const fs = require('fs')
const path = require('path')

const root = path.resolve(__dirname, '..')
const appJson = JSON.parse(fs.readFileSync(path.join(root, 'app.json'), 'utf8'))
const srcDir = path.join(root, 'assets', 'balance-2')
const files = fs.readdirSync(srcDir)

for (const target of Object.keys(appJson.targets || {})) {
  const dstDir = path.join(root, 'assets', target)
  if (dstDir === srcDir) continue
  fs.mkdirSync(dstDir, { recursive: true })
  for (const file of files) {
    fs.copyFileSync(path.join(srcDir, file), path.join(dstDir, file))
  }
}
console.log('Synced watch assets for', Object.keys(appJson.targets || {}).length, 'targets')
