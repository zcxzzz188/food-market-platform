<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { submitMerchantCertification, uploadCertificationFile } from '../api/merchant.js'
import { certificationMaterials, submissionKinds } from '../shared/certification.js'
import { errorText } from '../shared/view.js'

const props = defineProps({ merchantRef: String, merchantType: String, stage: String, current: Object, disabled: Boolean })
const emit = defineEmits(['submitted', 'busy'])
const options = reactive({ individual: false, agencyProofRequired: false, licenseCodes: ['MAT-FQ-001'] })
const draft = reactive({})
const processKindCode = ref('')
const correctionNote = ref('')
const saving = ref(false)
const error = ref(null)
const kinds = computed(() => submissionKinds(props.current))
const definitions = computed(() => certificationMaterials(props.merchantType, props.stage, options))
const labels = { FIRST: '首次认证', CORRECTION: '补正', NORMAL_UPDATE: '正常更新（保留原有效资格）', REAUTHENTICATION: '重新认证' }
watch(kinds, (value) => { processKindCode.value = value[0] || '' }, { immediate: true })
watch(definitions, (items) => { for (const item of items) draft[item.code] ||= { summary: '', file: null, fileRef: '' } }, { immediate: true })

function selectFile(code, event) {
  draft[code].file = event.target.files[0] || null
  draft[code].fileRef = ''
}

async function submit() {
  saving.value = true
  emit('busy', true)
  error.value = null
  try {
    const materials = []
    for (const item of definitions.value) {
      const entry = draft[item.code]
      if (item.file && !entry.fileRef) entry.fileRef = (await uploadCertificationFile(entry.file)).fileRef
      materials.push({ materialCode: item.code,
        ...(item.file ? { fileRefs: [entry.fileRef] } : {}),
        ...(entry.summary.trim() ? { structuredFields: { [item.field]: entry.summary.trim() } } : {}),
      })
    }
    const result = await submitMerchantCertification(props.merchantRef, props.stage, {
      ...(props.current ? { expectedVersion: props.current.version } : {}),
      processKindCode: processKindCode.value,
      ...(props.stage === 'subject' ? { agencyProofRequired: options.agencyProofRequired } : {}),
      materials, ...(correctionNote.value ? { correctionNote: correctionNote.value } : {}),
    })
    emit('submitted', result)
  } catch (caught) { error.value = caught }
  finally { saving.value = false; emit('busy', false) }
}
</script>

<template>
  <section class="card">
    <h2>{{ stage === 'subject' ? '主体认证材料提交' : '经营资质认证材料提交' }}</h2>
    <p v-if="disabled" class="info-banner">{{ stage === 'subject' ? '须由平台管理员完成注册确认后提交。' : '须主体当前有效且资质适用门禁为 CLEAR；主体恢复后的人工重检由审核员办理。' }}</p>
    <p v-else-if="!kinds.length" class="info-banner">当前流程处理中，请等待人工结论；如被要求补正，刷新状态后办理。</p>
    <div v-if="error" class="error-banner" role="alert">{{ errorText(error) }}</div>
    <form class="stack-form" @submit.prevent="submit">
      <fieldset :disabled="disabled || saving || !kinds.length">
        <div class="form-grid">
          <div class="field"><label :for="`${stage}-process`">办理类型</label><select :id="`${stage}-process`" v-model="processKindCode" required><option v-for="kind in kinds" :key="kind" :value="kind">{{ labels[kind] }}</option></select></div>
          <div v-if="stage === 'subject'" class="field"><label :for="`${stage}-agency`">是否需要经办授权证明</label><select :id="`${stage}-agency`" v-model="options.agencyProofRequired"><option :value="false">本人办理，无需经办授权证明</option><option :value="true">委托经办，需授权证明</option></select></div>
          <div v-if="merchantType === 'FIXED_FOOD_MERCHANT' && stage === 'subject'" class="field"><label for="fixed-subject-kind">固定商户主体类型</label><select id="fixed-subject-kind" v-model="options.individual"><option :value="false">企业</option><option :value="true">个体工商户</option></select></div>
          <div v-if="merchantType === 'FIXED_FOOD_MERCHANT' && stage === 'qualification'" class="field wide"><span>依法适用的经营凭证（仅选实际适用项；均不适用须由审核员核实并说明依据）</span><label v-for="(label, code) in { 'MAT-FQ-001': '食品经营许可证', 'MAT-FQ-002': '预包装食品备案', 'MAT-FQ-003': '其他许可' }" :key="code"><input v-model="options.licenseCodes" type="checkbox" :value="code" />{{ label }}</label></div>
          <template v-for="item in definitions" :key="item.code">
            <div v-if="item.file" class="field"><label :for="`${stage}-${item.code}-file`">{{ item.label }} · {{ item.code }}</label><input :id="`${stage}-${item.code}-file`" type="file" accept="image/png,image/jpeg,application/pdf" :required="!draft[item.code].fileRef" @change="selectFile(item.code, $event)" /><small v-if="draft[item.code].fileRef">已校验上传：{{ draft[item.code].fileRef }}</small></div>
            <div class="field"><label :for="`${stage}-${item.code}-summary`">{{ item.label }}{{ item.file ? '摘要（可选）' : '（必填）' }}</label><textarea :id="`${stage}-${item.code}-summary`" v-model="draft[item.code].summary" :required="!item.file" maxlength="1000"></textarea></div>
          </template>
          <div class="field wide"><label :for="`${stage}-note`">补正或更新说明</label><textarea :id="`${stage}-note`" v-model.trim="correctionNote" maxlength="1000"></textarea></div>
        </div>
      </fieldset>
      <p class="muted">仅上传本阶段适用材料。健康证属于后续活动期材料，本阶段不收取；AI 辅助不替代人工认证结论。</p>
      <button class="button teal" :disabled="disabled || saving || !kinds.length">{{ saving ? '上传并提交中…' : '上传并提交认证' }}</button>
    </form>
  </section>
</template>

<style scoped>
fieldset { min-width: 0; margin: 0; padding: 0; border: 0; }
input[type="checkbox"] { width: auto; min-height: auto; margin-right: 8px; }
</style>
