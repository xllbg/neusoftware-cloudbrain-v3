import type {Trace} from '../api/rx'

// Lack of local coverage is not a missing patient field or a confirmed risk.
const localCoverageGaps = new Set([
  '未覆盖该诊断',
  '缺少组合规则',
  '药品库不匹配',
  '无法唯一关联过敏记录',
  '用药记录未唯一匹配',
])

export function showEvidencePath(path:Trace['paths'][number]):boolean {
  return !(path.risk==='UNKNOWN' && localCoverageGaps.has(path.reason))
}
