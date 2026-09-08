<script setup lang="ts">
defineProps<{ status: string }>();

const labels: Record<string, string> = {
  ACTIVE: '可选',
  OPEN: '可选',
  ENROLLMENT_OPEN: '选课中',
  IN_PROGRESS: '进行中',
  PLANNED: '未开始',
  PENDING: '处理中',
  SUCCESS: '已完成',
  FAILED: '未成功',
  ENROLLED: '已选',
  DROPPED: '已退选',
  CLOSED: '已结束',
  CANCELLED: '已取消',
  WITHDRAWN: '已退选',
  INACTIVE: '暂不可用',
};

function label(status: string): string {
  return labels[status] ?? '状态未知';
}

function tone(status: string): string {
  if (['SUCCESS', 'ACTIVE', 'OPEN', 'ENROLLMENT_OPEN', 'ENROLLED'].includes(status)) return 'success';
  if (['FAILED', 'CANCELLED', 'WITHDRAWN'].includes(status)) return 'danger';
  if (['PENDING', 'PLANNED', 'IN_PROGRESS'].includes(status)) return 'warning';
  return 'neutral';
}
</script>

<template>
  <span class="status-chip" :class="`status-${tone(status)}`">{{ label(status) }}</span>
</template>
