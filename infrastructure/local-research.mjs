// Windows x64 development tools. No model is started automatically.
import { createHash } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { existsSync, mkdirSync, createReadStream } from 'node:fs'
import { resolve } from 'node:path'

const cwd = resolve(import.meta.dirname, '../.local/ai8')
mkdirSync(cwd, { recursive: true })
async function download(name, url, digest) {
  const path = resolve(cwd, name)
  if (!existsSync(path)) {
    execFileSync('curl.exe', ['-fLsS', '--retry', '2', '--max-time', '900', url, '-o', path], {stdio:'inherit'})
  }
  const hash = createHash('sha256')
  for await (const block of createReadStream(path)) hash.update(block)
  if (hash.digest('hex') !== digest) throw new Error('Digest mismatch. Inspect ' + path)
  console.log('Verified', name)
}

for (const [model, digest] of [
  ['all-minilm', '797b70c4edf85907fe0a49eb85811256f65fa0f7bf52166b147fd16be2be4662'],
  ['qwen2.5', 'c5396e06af294bd101b30dce59131a76d2b773e76950acc870eda801d3ab0515'],
]) {
  await download(model+'.gguf','https://registry.ollama.ai/v2/library/'+model+'/blobs/sha256:'+digest,digest)
}
await download('runner.zip',
  'https://github.com/ggml-org/llama.cpp/releases/download/b13526/llama-b13526-bin-win-cpu-x64.zip',
  '143ba3c139075cff930f65b2a8a042e4fdfbb1494df7d594e785d2d8a5477be2')
if (!existsSync(resolve(cwd, 'runner/llama-server.exe'))) {
  mkdirSync(resolve(cwd, 'runner'), { recursive: true })
  execFileSync('tar.exe', ['-xf','runner.zip','-C','runner'], { cwd, stdio:'inherit' })
}
