import { definePlugin } from '@halo-dev/ui-shared'
import { markRaw } from 'vue'
import SpeedtestIcon from './icons/SpeedtestIcon.vue'

export default definePlugin({
  components: {},
  routes: [
    {
      parentName: 'Root',
      route: {
        path: '/speedtest',
        name: 'Speedtest',
        component: () => import('./views/SpeedtestView.vue'),
        meta: {
          title: '网络测速',
          searchable: true,
          permissions: ['plugin:speedtest:view'],
          menu: {
            name: '网络测速',
            group: 'tool',
            icon: markRaw(SpeedtestIcon),
            priority: 0,
            mobile: true,
          },
        },
      },
    },
  ],
  extensionPoints: {},
})