import lin from './interviewer.glb?url'
import linPoster from './interviewer.webp'
import zhou from './zhou.glb?url'
import zhouPoster from './zhou.webp'
import chen from './chen.glb?url'
import chenPoster from './chen.webp'
import gu from './gu.glb?url'
import guPoster from './gu.webp'
import xu from './xu.glb?url'
import xuPoster from './xu.webp'
import cheng from './cheng.glb?url'
import chengPoster from './cheng.webp'

// GLB imports resolve to URLs. Only the selected host downloads a 3D model.
export const hosts = [
  { id: 'zhou', name: '周老师', style: '严谨沉稳', poster: zhouPoster, model: zhou },
  { id: 'chen', name: '陈老师', style: '温和亲切', poster: chenPoster, model: chen },
  { id: 'gu', name: '顾老师', style: '资深严肃', poster: guPoster, model: gu },
  { id: 'xu', name: '许老师', style: '干练利落', poster: xuPoster, model: xu },
  { id: 'cheng', name: '程老师', style: '轻松自然', poster: chengPoster, model: cheng },
  { id: 'lin', name: '林老师', style: '知性专业', poster: linPoster, model: lin }
] as const

export type Interviewer = (typeof hosts)[number]
export const hostKey = 'mockround.interviewer'
export function interviewerFor(sessionId?: number): Interviewer {
  const id = (sessionId && sessionStorage.getItem(hostKey + '.' + sessionId)) || localStorage.getItem(hostKey)
  return hosts.find((host) => host.id === id) ?? hosts.find((host) => host.id === 'lin')!
}
