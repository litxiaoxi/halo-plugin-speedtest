<script setup lang="ts">
import { axiosInstance } from '@halo-dev/api-client'
import {
  IconPlug,
  VAlert,
  VButton,
  VCard,
  VLoading,
  VPageHeader,
  VTag,
} from '@halo-dev/components'
import { onMounted, ref } from 'vue'

interface SpeedTestConfig {
  enabled: boolean
  testDurationSeconds: number
  connections: number
  maxDownloadBytes: number
  maxUploadBytes: number
  chunkSizeBytes: number
  pingSamples: number
  version: string
}

interface SpeedTestLimits {
  maxConcurrentPerIp: number
  maxBytesPerMinutePerIp: number
  maxRequestsPerMinutePerIp: number
  globalMaxStreams: number
}

interface SpeedTestStatus {
  enabled: boolean
  publicPath: string
  publicUrl: string
  config: SpeedTestConfig
  limits: SpeedTestLimits
  version: string
}

const loading = ref(true)
const error = ref('')
const status = ref<SpeedTestStatus>()
const copied = ref(false)
let copiedTimer: ReturnType<typeof setTimeout> | undefined

async function load() {
  loading.value = true
  error.value = ''
  try {
    const { data } = await axiosInstance.get<SpeedTestStatus>(
      '/apis/console.api.speedtest.litx.cn/v1alpha1/status'
    )
    status.value = data
  } catch {
    status.value = undefined
    error.value = '无法读取测速状态，请确认插件已启用且当前账号有查看权限。'
  } finally {
    loading.value = false
  }
}

function openPublicPage() {
  if (!status.value) {
    return
  }
  window.open(status.value.publicUrl, '_blank', 'noopener,noreferrer')
}

async function copyPublicUrl() {
  if (!status.value) {
    return
  }
  const value = status.value.publicUrl
  try {
    await navigator.clipboard.writeText(value)
  } catch {
    fallbackCopy(value)
  }
  copied.value = true
  if (copiedTimer) {
    clearTimeout(copiedTimer)
  }
  copiedTimer = setTimeout(() => {
    copied.value = false
  }, 1600)
}

function fallbackCopy(value: string) {
  const textarea = document.createElement('textarea')
  textarea.value = value
  textarea.setAttribute('readonly', '')
  textarea.style.position = 'fixed'
  textarea.style.opacity = '0'
  document.body.appendChild(textarea)
  textarea.select()
  document.execCommand('copy')
  document.body.removeChild(textarea)
}

function formatBytes(bytes: number): string {
  const mib = bytes / 1024 / 1024
  if (mib >= 1024) {
    return `${(mib / 1024).toFixed(1)} GiB`
  }
  return `${mib.toFixed(0)} MiB`
}

onMounted(load)
</script>

<template>
  <VPageHeader title="网络测速">
    <template #icon>
      <IconPlug />
    </template>
    <template #actions>
      <VButton size="sm" variant="soft" :loading="loading" @click="load">
        刷新
      </VButton>
    </template>
  </VPageHeader>

  <div class="speedtest-console">
    <VLoading v-if="loading" />

    <VAlert
      v-else-if="error"
      color="danger"
      title="无法加载测速状态"
      :description="error"
      :closable="false"
    />

    <template v-else-if="status">
      <VCard>
        <div class="stc-row">
          <div>
            <h2 class="stc-title">公共测速页</h2>
            <p class="stc-desc">
              访客通过该地址测量浏览器到本站的下载、上传、延迟和抖动。
            </p>
          </div>
          <VTag :color="status.enabled ? 'success' : 'neutral'">
            {{ status.enabled ? '已开启' : '已关闭' }}
          </VTag>
        </div>

        <div class="stc-url">
          <code>{{ status.publicUrl }}</code>
          <div class="stc-url-actions">
            <VButton size="sm" color="neutral" variant="soft" @click="copyPublicUrl">
              {{ copied ? '已复制' : '复制链接' }}
            </VButton>
            <VButton size="sm" color="primary" variant="solid" @click="openPublicPage">
              打开测速页
            </VButton>
          </div>
        </div>

        <VAlert
          v-if="!status.enabled"
          color="warning"
          title="公共页尚未开启"
          description="请前往 插件 → 网络测速 → 设置，开启“启用公共测速页”。"
          :closable="false"
        />
      </VCard>

      <VCard title="测试参数">
        <div class="stc-grid">
          <div class="stc-item">
            <span>单次阶段时长</span>
            <strong>{{ status.config.testDurationSeconds }} 秒</strong>
          </div>
          <div class="stc-item">
            <span>并发连接数</span>
            <strong>{{ status.config.connections }} 路</strong>
          </div>
          <div class="stc-item">
            <span>单请求下载上限</span>
            <strong>{{ formatBytes(status.config.maxDownloadBytes) }}</strong>
          </div>
          <div class="stc-item">
            <span>单请求上传上限</span>
            <strong>{{ formatBytes(status.config.maxUploadBytes) }}</strong>
          </div>
        </div>
      </VCard>

      <VCard title="限流与防护">
        <div class="stc-grid">
          <div class="stc-item">
            <span>每 IP 并发流</span>
            <strong>{{ status.limits.maxConcurrentPerIp }}</strong>
          </div>
          <div class="stc-item">
            <span>每 IP 字节预算</span>
            <strong>{{ formatBytes(status.limits.maxBytesPerMinutePerIp) }} / 分钟</strong>
          </div>
          <div class="stc-item">
            <span>每 IP 请求上限</span>
            <strong>{{ status.limits.maxRequestsPerMinutePerIp }} / 分钟</strong>
          </div>
          <div class="stc-item">
            <span>全站并发流</span>
            <strong>{{ status.limits.globalMaxStreams }}</strong>
          </div>
        </div>
      </VCard>

      <VCard title="反向代理提示">
        <p class="stc-desc">
          如果上传返回 413，请检查 nginx 的 <code>client_max_body_size</code>；
          如果测速明显偏低，请关闭测速路径的 <code>proxy_buffering</code> 和
          <code>gzip</code>。
        </p>
        <pre class="stc-code">client_max_body_size 32m;

location /apis/api.speedtest.litx.cn/ {
    proxy_request_buffering off;
    proxy_buffering off;
    gzip off;
}</pre>
      </VCard>

      <VCard title="修改设置">
        <p class="stc-desc">
          在 Halo 控制台进入 <strong>插件 → 网络测速 → 设置</strong>，修改开关、时长、
          单次上限和限流参数。保存后无需重启插件，公共页与接口会在下一次请求生效。
        </p>
      </VCard>

      <p class="stc-footer">插件版本 {{ status.version }}</p>
    </template>
  </div>
</template>

<style scoped>
.speedtest-console {
  display: flex;
  flex-direction: column;
  gap: 16px;
  max-width: 980px;
  margin: 0 auto;
  padding: 0 16px 32px;
}

.stc-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.stc-title {
  margin: 0;
  font-size: 0.98rem;
  font-weight: 600;
}

.stc-desc {
  margin: 6px 0 0;
  font-size: 0.84rem;
  line-height: 1.65;
  opacity: 0.72;
}

.stc-desc code {
  font-size: 0.8rem;
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--color-fill-quaternary, rgba(148, 163, 184, 0.14));
}

.stc-url {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 16px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--color-fill-quaternary, rgba(148, 163, 184, 0.12));
}

.stc-url code {
  flex: 1;
  min-width: 0;
  overflow: auto;
  white-space: nowrap;
  font-size: 0.82rem;
}

.stc-url-actions {
  display: flex;
  flex-shrink: 0;
  gap: 8px;
}

.stc-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.stc-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 12px;
  border-radius: 8px;
  background: var(--color-fill-quaternary, rgba(148, 163, 184, 0.1));
}

.stc-item span {
  font-size: 0.76rem;
  opacity: 0.66;
}

.stc-item strong {
  font-size: 0.95rem;
  font-weight: 600;
}

.stc-code {
  margin: 14px 0 0;
  padding: 12px;
  border-radius: 8px;
  background: var(--color-fill-quaternary, rgba(148, 163, 184, 0.12));
  font-size: 0.78rem;
  line-height: 1.65;
  overflow: auto;
}

.stc-footer {
  margin: 0;
  font-size: 0.75rem;
  text-align: right;
  opacity: 0.55;
}

@media (max-width: 640px) {
  .stc-row {
    flex-direction: column;
  }

  .stc-url {
    flex-direction: column;
    align-items: stretch;
  }

  .stc-url-actions {
    justify-content: flex-end;
  }

  .stc-grid {
    grid-template-columns: 1fr;
  }
}
</style>