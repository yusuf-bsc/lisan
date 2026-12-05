// adb reverse lands on 127.0.0.1, while Vite on Windows listens on ::1 only. Bridge 127.0.0.1:5174 -> [::1]:5173.
//   node tools/adb-bridge.mjs   then   adb reverse tcp:5173 tcp:5174   (phone keeps the origin http://localhost:5173)
import net from 'node:net'
net.createServer((c) => {
  const up = net.connect({ host: '::1', port: 5173 })
  c.pipe(up).pipe(c)
  const end = () => { c.destroy(); up.destroy() }
  c.on('error', end); up.on('error', end)
}).listen(5174, '127.0.0.1', () => console.log('bridge 127.0.0.1:5174 -> [::1]:5173'))
