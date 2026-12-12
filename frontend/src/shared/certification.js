const material = (code, label, field, file = true) => ({ code, label, field, file })

// 与 Java validateMaterials 的条件收取一致；不包含活动期或禁收材料。
export function certificationMaterials(merchantType, stage, { individual = false, agencyProofRequired = false, licenseCodes = ['MAT-FQ-001'] } = {}) {
  if (merchantType === 'FIXED_FOOD_MERCHANT' && stage === 'subject') {
    return [material(individual ? 'MAT-FS-003' : 'MAT-FS-001', individual ? '个体工商户营业执照' : '企业营业执照', 'FS_NAME_SUMMARY'),
      ...(agencyProofRequired ? [material(individual ? 'MAT-FS-004' : 'MAT-FS-002', '经办授权证明', 'FS_AGENCY_RELATION_SUMMARY')] : [])]
  }
  if (merchantType === 'FOOD_STALL' && stage === 'subject') {
    return [material('MAT-VS-001', '身份受控核验结果（不收身份证原件）', 'VS_IDENTITY_CHECK_RESULT', false),
      material('MAT-VS-002', '持卡人与登记主体同一性摘要', 'VS_HOLDER_SUMMARY', false),
      material('MAT-VQ-001', '浙江食品摊贩登记卡', 'VQ_REGISTRATION_CARD_SUMMARY'),
      ...(agencyProofRequired ? [material('MAT-VS-003', '经办授权证明', 'VS_AGENCY_RELATION_SUMMARY')] : [])]
  }
  if (merchantType === 'FIXED_FOOD_MERCHANT' && stage === 'qualification') {
    return [material('MAT-FQ-001', '食品经营许可证', 'FQ_FOOD_LICENSE_SUMMARY'),
      material('MAT-FQ-002', '仅销售预包装食品备案', 'FQ_PREPACKAGED_FOOD_FILING_SUMMARY'),
      material('MAT-FQ-003', '其他依法适用的经营许可', 'FQ_OTHER_PERMIT_SUMMARY')].filter((item) => licenseCodes.includes(item.code))
      .concat(material('MAT-FQ-004', '最小经营资质摘要', 'FQ_MINIMUM_QUALIFICATION_SUMMARY', false))
  }
  if (merchantType === 'FOOD_STALL' && stage === 'qualification') {
    return [material('MAT-VQ-001', '浙江食品摊贩登记卡', 'VQ_REGISTRATION_CARD_SUMMARY'),
      material('MAT-VQ-002', '经营地点、时间及属地摘要', 'VQ_LOCATION_TIME_JURISDICTION_SUMMARY', false),
      material('MAT-VQ-003', '经营范围与有效期限摘要', 'VQ_BUSINESS_SCOPE_VALIDITY_SUMMARY', false)]
  }
  throw new Error('未知商户或认证类型。')
}

export function submissionKinds(current) {
  if (!current) return ['FIRST']
  if (current.processStatusCode === 'CORRECTION_REQUIRED') return ['CORRECTION']
  if (current.processStatusCode !== 'CLOSED') return []
  return current.currentEffectStatusCode === 'APPROVED_VALID' ? ['NORMAL_UPDATE'] : ['REAUTHENTICATION']
}

export function canReviewCertification(current) {
  return !!current && current.subjectApplicabilityGateCode !== 'SUBJECT_INVALID_SUSPENDED'
    && (current.processStatusCode !== 'CLOSED' || current.subjectApplicabilityGateCode === 'SUBJECT_RECHECK_REQUIRED')
}

export const MERCHANT_TYPE_LABELS = {
  FIXED_FOOD_MERCHANT: '固定经营食品商户（企业/个体）',
  FOOD_STALL: '浙江食品摊贩',
}

export const REGISTRATION_STATUS_LABELS = {
  IN_PROGRESS: '入驻核验中',
  CORRECTION_REQUIRED: '注册资料待补正',
  REGISTRATION_COMPLETED: '主体建档已确认',
  IDENTITY_OWNERSHIP_DISPUTED: '主体归属争议处理中',
  MERCHANT_TYPE_REVIEW_REQUIRED: '商户类型核对中',
  NOT_ESTABLISHED: '注册未成立',
}

export const EFFECT_STATUS_LABELS = {
  NOT_SUBMITTED: '尚未生效',
  APPROVED_VALID: '已通过（当前有效）',
  REJECTED: '未通过',
  INVALIDATED: '已失效',
}

export const PROCESS_STATUS_LABELS = {
  IN_REVIEW: '平台审核中',
  CORRECTION_REQUIRED: '需补正材料',
  CLOSED: '已办结',
}

export const DECISION_LABELS = {
  APPROVED: '通过',
  CORRECTION_REQUIRED: '要求补正',
  REJECTED: '不通过',
}

export const MATERIAL_LABELS = {
  'MAT-FS-001': '企业营业执照',
  'MAT-FS-002': '企业经办授权证明',
  'MAT-FS-003': '个体工商户营业执照',
  'MAT-FS-004': '个体工商户经办授权证明',
  'MAT-FQ-001': '食品经营许可证',
  'MAT-FQ-002': '仅销售预包装食品备案',
  'MAT-FQ-003': '其他依法适用的经营许可',
  'MAT-FQ-004': '经营范围与最小资质摘要',
  'MAT-VS-001': '经营者实名核验说明（不收身份证原件）',
  'MAT-VS-002': '持卡人与经营者同一性说明',
  'MAT-VS-003': '摊贩经办授权证明',
  'MAT-VQ-001': '浙江食品摊贩登记卡',
  'MAT-VQ-002': '核准经营地点、时段及属地',
  'MAT-VQ-003': '核准经营范围与登记卡有效期',
}

export const STRUCTURED_FIELD_LABELS = {
  FS_NAME_SUMMARY: '主体/商铺名称',
  FS_IDENTITY_CODE_SUMMARY: '统一社会信用代码/证照号',
  FS_LEGAL_REPRESENTATIVE_SUMMARY: '法定代表人',
  FS_OPERATOR_SUMMARY: '经营者姓名',
  FS_ADDRESS_SUMMARY: '经营场所/住所',
  FS_REGISTRATION_STATUS: '证照有效期/登记状态',
  FS_BUSINESS_SCOPE_SUMMARY: '营业执照经营范围',
  FS_ISSUING_AUTHORITY_SUMMARY: '发证机关',
  FS_AGENCY_RELATION_SUMMARY: '经办授权说明',
  VS_IDENTITY_CHECK_RESULT: '经营者实名核验结果',
  VS_HOLDER_SUMMARY: '持卡人/经营者姓名',
  VS_AGENCY_RELATION_SUMMARY: '经办授权说明',
  FQ_FOOD_LICENSE_SUMMARY: '食品经营许可证摘要',
  FQ_PREPACKAGED_FOOD_FILING_SUMMARY: '预包装食品备案摘要',
  FQ_OTHER_PERMIT_SUMMARY: '其他经营许可摘要',
  FQ_MINIMUM_QUALIFICATION_SUMMARY: '主营食品项目与资质摘要',
  FQ_LICENSE_NUMBER_SUMMARY: '许可证/备案编号',
  FQ_VALIDITY_SUMMARY: '经营许可有效期',
  FQ_ISSUING_AUTHORITY_SUMMARY: '发证/备案机关',
  FQ_BUSINESS_SCOPE_SUMMARY: '许可经营范围',
  FQ_EXEMPTION_REASON: '依法豁免许可依据',
  VQ_REGISTRATION_CARD_SUMMARY: '摊贩登记卡信息',
  VQ_DOCUMENT_NUMBER_SUMMARY: '登记卡编号',
  VQ_ISSUING_AUTHORITY_SUMMARY: '发证街道/机关',
  VQ_LOCATION_TIME_JURISDICTION_SUMMARY: '经营地点、时段与属地',
  VQ_BUSINESS_SCOPE_VALIDITY_SUMMARY: '经营范围与有效期',
}

export const MATCH_STATUS_LABELS = {
  MATCH: '核对一致',
  MISMATCH: '存在差异，请重点核对原件',
  AI_MISSING: 'AI 未识别到此项',
  MERCHANT_MISSING: '商户未填写，请核对原件',
  UNAVAILABLE: '待人工核对原件',
}

export function resolveOnboardingProgress(status) {
  if (!status || !status.merchantRef) {
    return {
      ready: false,
      stepIndex: 1,
      headline: '尚未完成商户入驻，请先提交入驻资料',
      handler: '当前需您操作',
      missingItems: [
        '选择商户类型（固定经营食品商户或浙江食品摊贩）',
        '拍照上传营业执照与食品经营许可/备案（或摊贩登记卡），系统将自动识别预填表单',
        '核对表单后一次提交，即可进入平台联合审核',
      ],
      nextStepText: '点击下方按钮进入一站式入驻向导，上传证照并一次提交。',
      actionLabel: '去完成商户入驻',
      actionRoute: '/merchant-certifications',
      savedSummary: null,
      corrections: [],
    }
  }

  const savedSummary = {
    merchantRef: status.merchantRef,
    merchantTypeLabel: MERCHANT_TYPE_LABELS[status.merchantTypeCode] || status.merchantTypeCode,
    identitySummary: status.registrationIdentitySummary || '已建档',
    subjectLabel: status.subject
      ? `${EFFECT_STATUS_LABELS[status.subject.currentEffectStatusCode] || status.subject.currentEffectStatusCode}（${PROCESS_STATUS_LABELS[status.subject.processStatusCode] || status.subject.processStatusCode}）`
      : '尚未提交',
    qualificationLabel: status.qualification
      ? `${EFFECT_STATUS_LABELS[status.qualification.currentEffectStatusCode] || status.qualification.currentEffectStatusCode}（${PROCESS_STATUS_LABELS[status.qualification.processStatusCode] || status.qualification.processStatusCode}）`
      : '尚未提交',
  }

  if (status.subjectUsable && status.qualificationUsable) {
    return {
      ready: true,
      stepIndex: 3,
      headline: '入驻已完成，主体认证与经营资质认证均处于有效状态',
      handler: '已完成，无需等待',
      missingItems: [],
      nextStepText: '您现在可以直接前往「我的活动申请」选择市集并提交报名。',
      actionLabel: '去报名参加市集',
      actionRoute: '/activity-applications',
      savedSummary,
      corrections: [],
    }
  }

  if (['IDENTITY_OWNERSHIP_DISPUTED', 'MERCHANT_TYPE_REVIEW_REQUIRED', 'NOT_ESTABLISHED'].includes(status.registrationStatusCode)) {
    const isNotEst = status.registrationStatusCode === 'NOT_ESTABLISHED'
    return {
      ready: false,
      stepIndex: 2,
      headline: REGISTRATION_STATUS_LABELS[status.registrationStatusCode] || '注册治理处理中',
      handler: isNotEst ? '注册未成立' : '平台管理员核实处理中',
      missingItems: [
        status.registrationStatusCode === 'IDENTITY_OWNERSHIP_DISPUTED'
          ? '检测到主体证照识别信息存在重复或归属争议，需平台管理员核实归属后方可继续放行'
          : status.registrationStatusCode === 'MERCHANT_TYPE_REVIEW_REQUIRED'
            ? '审核员已上报商户类型与证照不匹配，需平台管理员核实处理'
            : '本次商户注册未成立，请联系平台管理员核查原因',
      ],
      nextStepText: '您已上传的证照和资料均已安全保留，等待平台管理员处理完成。',
      actionLabel: '查看我的入驻资料',
      actionRoute: '/merchant-certifications',
      savedSummary,
      corrections: [],
    }
  }

  const corrections = []
  const missingItems = []
  if (!status.subject) {
    missingItems.push('主体认证材料尚未提交')
  } else if (status.subject.processStatusCode === 'CORRECTION_REQUIRED') {
    corrections.push({
      stage: 'subject',
      stageLabel: '主体认证',
      reason: status.subject.decisionReason || '请按要求补充或重传主体证照',
      scope: status.subject.correctionScope || '',
      dueAt: status.subject.rectificationDueAt || null,
    })
    missingItems.push(`主体认证需补正：${status.subject.decisionReason || '请重新上传清晰证照并核对信息'}`)
  } else if (!status.subjectUsable && status.subject.processStatusCode === 'CLOSED') {
    missingItems.push('主体认证未通过或已失效，请重新提交主体认证材料')
  } else if (status.subject.processStatusCode === 'IN_REVIEW') {
    missingItems.push('主体认证正在等待平台认证审核员审核')
  }

  if (!status.qualification) {
    missingItems.push('经营资质认证材料尚未提交')
  } else if (status.qualification.processStatusCode === 'CORRECTION_REQUIRED') {
    corrections.push({
      stage: 'qualification',
      stageLabel: '经营资质认证',
      reason: status.qualification.decisionReason || '请按要求补充或重传经营资质证照',
      scope: status.qualification.correctionScope || '',
      dueAt: status.qualification.rectificationDueAt || null,
    })
    missingItems.push(`经营资质认证需补正：${status.qualification.decisionReason || '请补充有效食品经营资质材料'}`)
  } else if (status.qualification.subjectApplicabilityGateCode === 'SUBJECT_RECHECK_REQUIRED') {
    missingItems.push('主体已恢复，经营资质等待平台审核员人工重检')
  } else if (status.qualification.subjectApplicabilityGateCode === 'SUBJECT_INVALID_SUSPENDED') {
    missingItems.push('因主体认证暂未生效，经营资质适用已暂停，请先恢复主体认证')
  } else if (!status.qualificationUsable && status.qualification.processStatusCode === 'CLOSED') {
    missingItems.push('经营资质认证未通过或已失效，请重新提交经营资质材料')
  } else if (status.qualification.processStatusCode === 'IN_REVIEW') {
    missingItems.push('经营资质认证正在等待平台认证审核员审核')
  }

  const merchantActionNeeded = corrections.length > 0
    || !status.subject || !status.qualification
    || (status.subject.processStatusCode === 'CLOSED' && !status.subjectUsable)
    || (status.qualification.processStatusCode === 'CLOSED' && !status.qualificationUsable && status.qualification.subjectApplicabilityGateCode === 'CLEAR')

  return {
    ready: false,
    stepIndex: 2,
    headline: corrections.length > 0
      ? '部分证照需补正，补传后即可继续审核'
      : merchantActionNeeded
        ? '尚有入驻认证项待补充提交'
        : '入驻资料已提交，平台审核员正在核验中',
    handler: merchantActionNeeded ? '当前需您补传或完善资料' : '平台认证审核员审单中',
    missingItems,
    nextStepText: corrections.length > 0
      ? '已通过的项目无需重填，请前往商户入驻页仅补传被打回的单项证照。'
      : merchantActionNeeded
        ? '您已保存的资料均已保留，请前往商户入驻页补充缺少的认证项。'
        : '审核员将在一页内并行核验您的主体与经营资质，审核结果会第一时间通知您。',
    actionLabel: corrections.length > 0 ? '去补正被打回的材料' : merchantActionNeeded ? '去完善入驻资料' : '查看入驻审核进度',
    actionRoute: '/merchant-certifications',
    savedSummary,
    corrections,
  }
}
