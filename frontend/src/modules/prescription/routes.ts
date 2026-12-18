import type { RouteRecordRaw } from 'vue-router'

// 第二组 · 处方助手，路径前缀 /prescription
export default [{
  path:'/prescription/:encounterId',
  component:()=>import('./views/PrescriptionView.vue'),
  props: true,
}] satisfies RouteRecordRaw[]
