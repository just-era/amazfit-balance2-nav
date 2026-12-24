import { BaseApp } from '@zeppos/zml/base-app'

App(
  BaseApp({
    globalData: {},
    onCreate() {
      console.log('Amazfit Nav app created')
    },
    onDestroy() {
      console.log('Amazfit Nav app destroyed')
    }
  })
)
