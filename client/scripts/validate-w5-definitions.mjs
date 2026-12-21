import { spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'

const isWindows = process.platform === 'win32'
const result = spawnSync(
  isWindows ? 'pnpm.cmd' : 'pnpm',
  ['--filter', '@r4/renderer', 'exec', 'vitest', 'run', 'src/w5-definitions.test.ts'],
  {
    cwd: fileURLToPath(new URL('..', import.meta.url)),
    env: { ...process.env, W5_GATE: '1' },
    stdio: 'inherit',
    shell: isWindows
  }
)

if (result.error) throw result.error
process.exit(result.status ?? 1)
