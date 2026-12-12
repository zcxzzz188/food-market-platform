<script setup>
import { computed } from 'vue'
import { navigate } from '../router/index.js'
import { resolveOnboardingProgress } from '../shared/certification.js'
import { formatDate } from '../shared/view.js'

const props = defineProps({
  status: { type: Object, default: null },
  currentPage: { type: String, default: '' },
  compact: { type: Boolean, default: false },
})

const progress = computed(() => resolveOnboardingProgress(props.status))
const steps = [
  { index: 1, title: '填写信息与上传证照', desc: '选类型、传证照、自动识别回填核对后一次提交' },
  { index: 2, title: '平台联合核验', desc: '审核员并行核验主体与经营资质，单项不通过可单独补正' },
  { index: 3, title: '入驻完成可报名', desc: '主体与经营资质双有效，可立即报名参加美食市集' },
]

function goAction() {
  navigate(progress.value.actionRoute)
}
</script>

<template>
  <section class="card onboarding-guide" :class="{ ready: progress.ready }">
    <div class="card-header">
      <div>
        <span class="eyebrow">{{ progress.ready ? 'ONBOARDING COMPLETE' : 'ONBOARDING PROGRESS' }}</span>
        <h2>{{ progress.headline }}</h2>
        <p>{{ progress.nextStepText }}</p>
      </div>
      <span class="badge" :class="{ warning: !progress.ready && !progress.corrections.length, danger: progress.corrections.length > 0 }">
        {{ progress.handler }}
      </span>
    </div>

    <ol class="guide-steps" aria-label="商户入驻进度">
      <li
        v-for="step in steps"
        :key="step.index"
        class="guide-step"
        :class="{
          done: progress.stepIndex > step.index || (progress.ready && step.index === 3),
          active: !progress.ready && progress.stepIndex === step.index,
        }"
      >
        <span class="guide-step-num">{{ progress.stepIndex > step.index || (progress.ready && step.index === 3) ? '✓' : step.index }}</span>
        <div>
          <strong>{{ step.title }}</strong>
          <small v-if="!compact">{{ step.desc }}</small>
        </div>
      </li>
    </ol>

    <div v-if="progress.savedSummary" class="guide-saved">
      <h3>已保存的入驻资料</h3>
      <dl class="definition-list">
        <dt>商户名称 / 摘要</dt>
        <dd>{{ progress.savedSummary.identitySummary }}</dd>
        <dt>商户类型</dt>
        <dd>{{ progress.savedSummary.merchantTypeLabel }}</dd>
        <dt>主体认证进度</dt>
        <dd>{{ progress.savedSummary.subjectLabel }}</dd>
        <dt>经营资质进度</dt>
        <dd>{{ progress.savedSummary.qualificationLabel }}</dd>
      </dl>
    </div>

    <div v-if="progress.corrections.length" class="guide-corrections">
      <h3>需您补正的项目（其他项目无需重复填写）</h3>
      <article v-for="item in progress.corrections" :key="item.stage" class="correction-card">
        <strong>{{ item.stageLabel }} · 需补正</strong>
        <p>原因：{{ item.reason }}</p>
        <p v-if="item.scope">补正要求：{{ item.scope }}</p>
        <small v-if="item.dueAt">补正截止时间：{{ formatDate(item.dueAt) }}</small>
      </article>
    </div>

    <div v-else-if="progress.missingItems.length" class="guide-missing">
      <h3>当前待办与前置条件</h3>
      <ul>
        <li v-for="(item, idx) in progress.missingItems" :key="idx">{{ item }}</li>
      </ul>
    </div>

    <div class="form-actions" style="margin-top: 16px">
      <button
        v-if="currentPage !== progress.actionRoute"
        type="button"
        class="button teal"
        @click="goAction"
      >
        {{ progress.actionLabel }}
      </button>
      <slot name="actions" />
    </div>
  </section>
</template>

<style scoped>
.onboarding-guide { border-left: 4px solid var(--amber); }
.onboarding-guide.ready { border-left-color: var(--teal); }
.guide-steps {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  list-style: none;
  padding: 0;
  margin: 0 0 18px;
}
.guide-step {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  padding: 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--paper);
}
.guide-step.active {
  border-color: var(--teal);
  background: var(--teal-soft);
}
.guide-step.done {
  border-color: #b8e2d5;
  background: #ecfaf5;
}
.guide-step-num {
  display: grid;
  place-items: center;
  width: 24px;
  height: 24px;
  flex-shrink: 0;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 800;
  color: var(--navy);
  background: white;
  border: 1px solid var(--line-strong);
}
.guide-step.active .guide-step-num,
.guide-step.done .guide-step-num {
  color: white;
  background: var(--teal);
  border-color: var(--teal);
}
.guide-step strong { display: block; font-size: 13px; color: var(--navy); }
.guide-step small { display: block; margin-top: 3px; font-size: 12px; color: var(--muted); line-height: 1.45; }
.guide-saved {
  padding: 14px;
  border-radius: 10px;
  background: var(--paper);
  margin-bottom: 14px;
}
.guide-saved h3, .guide-missing h3, .guide-corrections h3 { font-size: 14px; margin-bottom: 8px; }
.guide-missing ul { margin: 0; padding-left: 18px; color: var(--ink); font-size: 13px; line-height: 1.7; }
.correction-card {
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid #f0c8c5;
  background: var(--danger-soft);
  margin-bottom: 10px;
  font-size: 13px;
}
.correction-card strong { display: block; color: var(--danger); margin-bottom: 4px; }
.correction-card p { margin: 0 0 4px; color: var(--ink); }
.correction-card small { color: var(--muted); }
@media (max-width: 780px) {
  .guide-steps { grid-template-columns: 1fr; }
}
</style>
