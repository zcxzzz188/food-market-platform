<script setup>
defineProps({ page: { type: Object, required: true }, loading: Boolean })
defineEmits(['change'])
</script>

<template>
  <nav class="form-actions" aria-label="列表分页" style="margin-top: 18px">
    <span class="muted">共 {{ page.total }} 条 · 第 {{ page.pageNum }} / {{ page.pages || 1 }} 页</span>
    <button class="button secondary small" type="button" :disabled="loading || page.pageNum <= 1" @click="$emit('change', page.pageNum - 1)">上一页</button>
    <button class="button secondary small" type="button" :disabled="loading || page.pageNum >= page.pages" @click="$emit('change', page.pageNum + 1)">下一页</button>
  </nav>
</template>
