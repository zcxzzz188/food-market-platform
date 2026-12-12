<script setup>
import { computed, ref, watch } from 'vue'
import * as api from '../api/closeout.js'
import { closeoutLabels } from '../shared/closeout.js'
import { errorText, formatDate } from '../shared/view.js'

const props = defineProps({
  marketRef: { type: String, required: true },
})

const preview = ref(null)
const selectedRefs = ref([])
const basisSummary = ref('依据商户报名时勾选的活动期公开展示授权及本场当前有效允许决定与摊位分配，预览核对后批量发布活动期摊位信息。')
const busy = ref(false)
const error = ref(null)
const notice = ref('')

const label = (code) => closeoutLabels[code] || code
const eligibleItems = computed(() => (preview.value?.items || []).filter((item) => item.eligibleForBatchPublish))
const allEligibleSelected = computed(() =>
  eligibleItems.value.length > 0 && eligibleItems.value.every((item) => selectedRefs.value.includes(item.onsiteRef)),
)

async function load() {
  if (!props.marketRef) return
  busy.value = true
  error.value = null
  try {
    preview.value = await api.getBatchPublicationPreview(props.marketRef)
    selectedRefs.value = (preview.value?.items || [])
      .filter((item) => item.eligibleForBatchPublish)
      .map((item) => item.onsiteRef)
  } catch (caught) {
    error.value = caught
    preview.value = null
  } finally {
    busy.value = false
  }
}

function toggleSelectAll() {
  if (allEligibleSelected.value) {
    selectedRefs.value = []
  } else {
    selectedRefs.value = eligibleItems.value.map((item) => item.onsiteRef)
  }
}

async function submitBatchPublish() {
  if (!selectedRefs.value.length) return
  busy.value = true
  error.value = null
  notice.value = ''
  try {
    const result = await api.batchPublishPublications(props.marketRef, {
      onsiteRefs: selectedRefs.value,
      basisSummary: basisSummary.value,
    })
    notice.value = `批量公示完成：本次发布 ${result.publishedCount} 个摊位（跳过已按授权公开 ${result.skippedCount} 个）。未勾选授权或已撤回的商户不会被公开。`
    await load()
  } catch (caught) {
    error.value = caught
  } finally {
    busy.value = false
  }
}

watch(() => props.marketRef, () => load(), { immediate: true })
</script>

<template>
  <section class="card">
    <div class="page-heading">
      <div>
        <h2>活动期摊位批量公示预览与发布</h2>
        <p>获准并分配摊位后，可在此集中预览各摊位报名公开授权状态，仅对已勾选授权且资格有效的摊位执行批量发布。</p>
      </div>
      <button class="button secondary" type="button" :disabled="busy" @click="load">刷新预览</button>
    </div>

    <div v-if="error" class="error-banner" role="alert">{{ errorText(error) }}</div>
    <div v-if="notice" class="success-banner" role="status">{{ notice }}</div>

    <template v-if="preview">
      <div class="batch-stats">
        <span>已分配摊位：<strong>{{ preview.totalAllocated }}</strong></span>
        <span>已勾选授权：<strong>{{ preview.consentedCount }}</strong></span>
        <span>未勾选授权（不公开）：<strong>{{ preview.unconsentedCount }}</strong></span>
        <span>商户已撤回：<strong>{{ preview.withdrawnCount }}</strong></span>
        <span>当前已公开：<strong>{{ preview.alreadyPublishedCount }}</strong></span>
        <span>本次可批量发布：<strong>{{ preview.publishableCount }}</strong></span>
      </div>

      <div class="info-banner">
        <p><strong>活动期引流展示：</strong>{{ preview.activePeriodRuleNotice }}</p>
        <p><strong>活动后长期展示（单独说明）：</strong>{{ preview.postEventRuleNotice }}</p>
        <p><strong>变更后须重新核对范围：</strong>{{ preview.recheckRuleNotice }}</p>
      </div>

      <p v-if="!preview.items.length" class="empty-state">本场尚无已分配摊位的现场参与记录。</p>

      <div v-else class="batch-table-wrap">
        <table class="batch-table">
          <thead>
            <tr>
              <th>
                <input
                  type="checkbox"
                  :checked="allEligibleSelected"
                  :disabled="!eligibleItems.length || busy"
                  aria-label="全选本次可批量发布的已授权摊位"
                  @change="toggleSelectAll"
                />
              </th>
              <th>摊位</th>
              <th>商户</th>
              <th>报名授权状态</th>
              <th>拟公开展示字段</th>
              <th>当前公开状态</th>
              <th>核验结论</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in preview.items" :key="item.onsiteRef" :class="{ mutedRow: !item.eligibleForBatchPublish }">
              <td>
                <input
                  v-model="selectedRefs"
                  type="checkbox"
                  :value="item.onsiteRef"
                  :disabled="!item.eligibleForBatchPublish || busy"
                />
              </td>
              <td>{{ item.boothCode }} · {{ item.boothLabel }}</td>
              <td>
                <a :href="`#/onsite-participations/${item.onsiteRef}`">{{ item.merchantRef }}</a>
              </td>
              <td>
                <span class="badge">{{ label(item.consentStatus) }}</span>
                <div v-if="item.consentedAt" class="small-note">授权于 {{ formatDate(item.consentedAt) }}</div>
                <div v-if="item.withdrawnAt" class="small-note">撤回于 {{ formatDate(item.withdrawnAt) }}</div>
              </td>
              <td>
                <div v-if="item.previewMerchantDisplayName || item.previewBoothDisplayName">
                  商户：{{ item.previewMerchantDisplayName || '不公开' }}<br />
                  摊位：{{ item.previewBoothDisplayName || '不公开' }}
                </div>
                <span v-else class="small-note">不公开（未授权）</span>
              </td>
              <td>
                {{ label(item.publicationState) }}
                <div v-if="item.consentSourceCode" class="small-note">{{ label(item.consentSourceCode) }}</div>
              </td>
              <td>
                <span v-if="item.eligibleForBatchPublish" class="ok-text">可纳入本次批量发布</span>
                <span v-else class="small-note">{{ item.ineligibleReason }}</span>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <form v-if="preview.items.length" class="stack-form" @submit.prevent="submitBatchPublish">
        <div class="field">
          <label for="batch-pub-basis">本次活动期批量发布依据（内部留痕，不向游客展示）</label>
          <textarea id="batch-pub-basis" v-model.trim="basisSummary" required maxlength="1000"></textarea>
        </div>
        <div class="form-actions">
          <button class="button teal" :disabled="busy || !selectedRefs.length">
            {{ busy ? '正在发布…' : `确认批量发布已选 ${selectedRefs.length} 个已授权摊位` }}
          </button>
          <a class="button secondary" :href="`#/public/markets/${marketRef}`">查看游客公开页</a>
        </div>
      </form>
    </template>
  </section>
</template>

<style scoped>
.batch-stats { display: flex; flex-wrap: wrap; gap: 14px; margin: 12px 0; font-size: 14px; }
.batch-table-wrap { overflow-x: auto; margin: 14px 0; }
.batch-table { width: 100%; border-collapse: collapse; font-size: 13px; }
.batch-table th, .batch-table td { padding: 8px 10px; border-bottom: 1px solid var(--line); text-align: left; vertical-align: top; }
.mutedRow { opacity: 0.72; }
.small-note { font-size: 12px; color: var(--muted); }
.ok-text { color: #0f766e; font-weight: 600; }
</style>
