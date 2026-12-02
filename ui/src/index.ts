import { definePlugin } from '@halo-dev/ui-shared'
import { IconPlug } from '@halo-dev/components'
import { markRaw } from 'vue'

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
            group: 'system',
            icon: markRaw(IconPlug),
            priority: 10,
          },
        },
      },
    },
  ],
  extensionPoints: {},
})