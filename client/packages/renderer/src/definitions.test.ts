import { readdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'
import { validateScaleDefinition } from './index'

const defsDir = fileURLToPath(new URL('../../../../docs/01-需求/量表定义', import.meta.url))

const files = readdirSync(defsDir)
  .filter((name) => name.endsWith('.json'))
  .sort()

describe('量表定义仓库校验', () => {
  it('docs/01-需求/量表定义 下全部定义通过严格校验', () => {
    expect(files.length).toBeGreaterThanOrEqual(13)
    const failures = files.flatMap((file) => {
      const raw = JSON.parse(readFileSync(join(defsDir, file), 'utf8')) as unknown
      const result = validateScaleDefinition(raw)
      return result.issues.map(
        (issue) => `${file} ${issue.path} ${issue.code} ${issue.message}`
      )
    })
    expect(failures).toEqual([])
  })

  it('H5-BNT 与 H8-MES 定义已交付', () => {
    expect(files).toContain('H5-BNT.json')
    expect(files).toContain('H8-MES.json')
  })
})
