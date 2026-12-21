import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'
import { validateScaleDefinition } from './index'

const defsDir = fileURLToPath(new URL('../../../../docs/01-需求/量表定义', import.meta.url))

const W5_DEFINITIONS = [
  'ADAS.json',
  'CDR.json',
  'H1-EDIN.json',
  'H2-MMSE.json',
  'H3-AVLT.json',
  'H4-VFT.json',
  'H5-BNT.json',
  'H6-STT.json',
  'H7-GDS.json',
  'H8-MES.json',
  'LMEM.json',
  'H9-FAQ.json',
  'H10-NPI.json',
  'H11-ECOG.json',
  'H12-PSQI.json',
  'H13-RBDSQ.json',
  'H14-ESS.json',
  'H15-MOCA.json',
  'H16-SCEN.json',
  'F9-HAMD.json',
  'F10-HAMA.json',
  'SCD-A.json',
  'SCD-B.json',
  'SCD-C.json',
  'SCD-D.json',
  'SCD-E.json',
  'SCD-F.json',
  'SCD-G.json',
  'SCD-I.json',
  'SCD-J.json',
  'SCD-K.json'
] as const

describe.runIf(process.env.W5_GATE === '1')('W5 全量定义准入门禁', () => {
  it('31 份定义全部存在且逐份通过严格校验', () => {
    const failures: string[] = []
    for (const file of W5_DEFINITIONS) {
      let raw: unknown
      try {
        raw = JSON.parse(readFileSync(join(defsDir, file), 'utf8')) as unknown
      } catch {
        failures.push(`${file} MISSING 未交付`)
        continue
      }
      const result = validateScaleDefinition(raw)
      failures.push(
        ...result.issues.map(
          (issue) => `${file} ${issue.path} ${issue.code} ${issue.message}`
        )
      )
    }
    expect(failures).toEqual([])
  })
})
