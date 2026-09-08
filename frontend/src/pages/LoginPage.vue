<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useSession } from '../session';

const route = useRoute();
const router = useRouter();
const session = useSession();
const ticket = ref(typeof route.query.ticket === 'string' ? route.query.ticket : '');
const submitting = ref(false);
const errorMessage = ref('');

async function exchange() {
  if (!ticket.value.trim() || submitting.value) return;
  submitting.value = true;
  errorMessage.value = '';
  try {
    await session.signInWithTicket(ticket.value);
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/courses';
    await router.replace(redirect.startsWith('/') ? redirect : '/courses');
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '登录失败，请稍后重试';
  } finally {
    submitting.value = false;
  }
}

onMounted(() => {
  if (ticket.value) void exchange();
});
</script>

<template>
  <section class="auth-page page-container">
    <div class="auth-story">
      <p class="eyebrow">统一身份入口</p>
      <h1>从学校教务系统，一步进入选课</h1>
      <p>使用学校统一身份认证登录，无需在这里再次输入账号和密码。</p>
      <ol class="auth-steps">
        <li><span>01</span>在学校教务系统完成登录</li>
        <li><span>02</span>选择“进入智慧选课”</li>
        <li><span>03</span>完成验证并进入课程广场</li>
      </ol>
    </div>
    <form class="auth-card" @submit.prevent="exchange">
      <div>
        <p class="eyebrow">统一身份认证</p>
        <h2>验证登录信息</h2>
        <p class="muted">从学校教务系统进入时，登录信息会自动填写。</p>
      </div>
      <label>
        登录凭证
        <textarea v-model="ticket" rows="4" autocomplete="one-time-code" placeholder="请输入登录凭证" />
      </label>
      <p v-if="errorMessage" class="alert alert-danger" role="alert">{{ errorMessage }}</p>
      <button class="button button-primary" type="submit" :disabled="submitting || !ticket.trim()">
        {{ submitting ? '正在验证…' : '验证并进入' }}
      </button>
      <RouterLink class="back-link" to="/courses">暂不登录，先浏览课程</RouterLink>
    </form>
  </section>
</template>
