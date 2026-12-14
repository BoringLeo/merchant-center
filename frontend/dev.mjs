import { createServer } from 'vite'

const requested = process.argv.slice(2)
if (requested.length > 1 || requested.some(site => !['h5', 'admin'].includes(site))) {
  throw new Error('用法 node dev.mjs [h5|admin]')
}
const servers = []
async function close() {
  await Promise.all(servers.map(server => server.close()))
}

try {
  for (const mode of requested.length ? requested : ['h5', 'admin']) {
    const server = await createServer({ mode, clearScreen: false })
    servers.push(server)
    await server.listen()
    console.log(mode === 'h5' ? '地推 H5' : '运营后台')
    server.printUrls()
  }
} catch (error) {
  await close()
  throw error
}

for (const signal of ['SIGINT', 'SIGTERM', 'SIGHUP']) {
  process.once(signal, async () => {
    await close()
    process.exit(0)
  })
}
