import { createApp } from 'vue'
import {
  ElButton, ElCheckbox, ElDialog, ElDropdown, ElDropdownItem, ElDropdownMenu,
  ElIcon, ElInput, ElLoading, ElOption, ElPagination, ElSelect, ElSkeleton,
  ElSwitch, ElTable, ElTableColumn, ElTag, ElTooltip, provideGlobalConfig,
} from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/es/components/button/style/css'
import 'element-plus/es/components/checkbox/style/css'
import 'element-plus/es/components/dialog/style/css'
import 'element-plus/es/components/dropdown/style/css'
import 'element-plus/es/components/icon/style/css'
import 'element-plus/es/components/input/style/css'
import 'element-plus/es/components/loading/style/css'
import 'element-plus/es/components/message/style/css'
import 'element-plus/es/components/message-box/style/css'
import 'element-plus/es/components/pagination/style/css'
import 'element-plus/es/components/select/style/css'
import 'element-plus/es/components/skeleton/style/css'
import 'element-plus/es/components/switch/style/css'
import 'element-plus/es/components/table/style/css'
import 'element-plus/es/components/tag/style/css'
import 'element-plus/es/components/tooltip/style/css'
import './admin.css'
import App from './App.vue'

const app = createApp(App)
provideGlobalConfig({ locale: zhCn }, app, true)
const controls = {
  ElButton, ElCheckbox, ElDialog, ElDropdown, ElDropdownItem, ElDropdownMenu,
  ElIcon, ElInput, ElOption, ElPagination, ElSelect, ElSkeleton, ElSwitch,
  ElTable, ElTableColumn, ElTag, ElTooltip,
}
for (const [name, control] of Object.entries(controls)) app.component(name, control)
app.use(ElLoading).mount('#app')
