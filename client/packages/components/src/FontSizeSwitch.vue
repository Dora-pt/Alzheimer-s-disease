<template>
  <button type="button" @click="toggle">
    字号：{{ currentLabel }}（点击切换为{{ nextLabel }}）
  </button>
</template>

<script setup lang="ts">
import { computed } from 'vue'

type FontSize = 'normal' | 'large'

const props = defineProps<{ modelValue: FontSize }>()
const emit = defineEmits<{ (e: 'update:modelValue', value: FontSize): void }>()

const currentLabel = computed(() => (props.modelValue === 'large' ? '大' : '标准'))
const nextLabel = computed(() => (props.modelValue === 'large' ? '标准' : '大'))

const toggle = () => {
  emit('update:modelValue', props.modelValue === 'normal' ? 'large' : 'normal')
}
</script>
