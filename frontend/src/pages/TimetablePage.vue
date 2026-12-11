<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { api } from '../api';
import type { CourseOfferingDetail } from '../types';
const offerings = ref<CourseOfferingDetail[]>([]);
const loading = ref(true);
const error = ref('');
const days = ['一','二','三','四','五','六','日'];
const entries = computed(() => offerings.value.flatMap(({offering,schedules}) =>
  schedules.map(slot => ({offering,slot}))).sort((a,b) => a.slot.startSection-b.slot.startSection));
async function refresh() {
  loading.value = true;
  error.value = '';
  try {
    const selected = await api.getEnrollments();
    offerings.value = await Promise.all(selected.map(row => api.getOffering(row.offeringId)));
  } catch {
    error.value = '无法读取课表，请重试';
  } finally {
    loading.value = false;
  }
}
onMounted(refresh);
</script>
<template>
  <section class="page-container content-section">
    <h1>我的周课表</h1>
    <button class="button button-secondary" :disabled="loading" @click="refresh">刷新课表</button>
    <p v-if="loading">正在读取课表…</p>
    <p v-else-if="error" role="alert">{{ error }}</p>
    <p v-else-if="!offerings.length">还没有已选课程</p>
    <template v-else>
      <section v-for="(day,index) in days" :key="day">
        <h2>周{{ day }}</h2>
        <p v-if="!entries.some(row => row.slot.dayOfWeek === index+1)">暂无课程</p>
        <p v-for="{offering,slot} in entries.filter(row => row.slot.dayOfWeek === index+1)" :key="slot.id">
          第{{ slot.startSection }}–{{ slot.endSection }}节 · {{ offering.courseName }} · {{ offering.sectionNo }}班 · {{ offering.teacherName }} · {{ slot.location }} · {{ offering.semesterName }} 第{{ slot.startWeek }}–{{ slot.endWeek }}周
        </p>
      </section>
      <p v-for="row in offerings.filter(row => !row.schedules.length)" :key="row.offering.id">{{ row.offering.courseName }} · 上课时间待定</p>
    </template>
  </section>
</template>
