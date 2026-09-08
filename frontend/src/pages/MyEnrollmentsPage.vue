<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { ApiError, api } from '../api';
import StatusChip from '../components/StatusChip.vue';
import type { CourseDetail, Enrollment } from '../types';

interface EnrollmentView extends Enrollment { course?: CourseDetail }

const items = ref<EnrollmentView[]>([]);
const loading = ref(true);
const droppingCourseId = ref<number | null>(null);
const message = ref('');
const errorMessage = ref('');

async function load() {
  loading.value = true;
  errorMessage.value = '';
  try {
    const enrollments = await api.getEnrollments();
    const courses = new Map<number, CourseDetail>();
    await Promise.all([...new Set(enrollments.map((item) => item.courseId))].map(async (courseId) => {
      courses.set(courseId, await api.getCourse(courseId));
    }));
    items.value = enrollments.map((item) => ({ ...item, course: courses.get(item.courseId) }));
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '已选课程加载失败';
  } finally {
    loading.value = false;
  }
}

async function drop(item: EnrollmentView) {
  if (!window.confirm(`确认退选“${item.course?.name || item.courseId}”吗？`)) return;
  droppingCourseId.value = item.courseId;
  message.value = '';
  errorMessage.value = '';
  try {
    const result = await api.drop(item.courseId);
    if (result.status === 'FAILED') {
      throw new ApiError(result.failureMessage || '退课失败', 409, undefined, result.requestId);
    }
    message.value = '退课成功';
    await load();
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '退课失败，请稍后重试';
  } finally {
    droppingCourseId.value = null;
  }
}

onMounted(load);
</script>

<template>
  <section class="page-container content-section">
    <div class="section-heading large-heading">
      <div><h1>我的课程</h1><p>这里展示你已选择的课程。</p></div>
      <RouterLink class="button button-secondary" to="/courses">继续选课</RouterLink>
    </div>
    <p v-if="message" class="alert alert-success">{{ message }}</p>
    <p v-if="errorMessage" class="alert alert-danger">{{ errorMessage }}</p>
    <div v-if="loading" class="detail-loading">正在读取个人课程…</div>
    <div v-else-if="items.length" class="enrollment-list">
      <article v-for="item in items" :key="item.id" class="enrollment-row">
        <div class="enrollment-course">
          <span v-if="item.course?.code" class="course-code">{{ item.course.code }}</span>
          <div><h3>{{ item.course?.name || '课程信息暂不可用' }}</h3><p>{{ item.course?.credits }} 学分</p></div>
        </div>
        <div class="enrollment-meta"><StatusChip :status="item.status" /><span>选课时间 {{ new Date(item.enrolledAt).toLocaleString('zh-CN') }}</span></div>
        <button class="button button-danger" type="button" :disabled="droppingCourseId === item.courseId" @click="drop(item)">
          {{ droppingCourseId === item.courseId ? '正在退课…' : '退选' }}
        </button>
      </article>
    </div>
    <div v-else class="empty-state"><strong>还没有已选课程</strong><p>前往课程广场，选择适合你的教学班。</p><RouterLink class="button button-primary" to="/courses">浏览课程</RouterLink></div>
  </section>
</template>
