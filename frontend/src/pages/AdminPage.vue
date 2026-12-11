<script setup lang="ts">
import { onMounted, ref } from 'vue';
import AdminCatalog from '../components/AdminCatalog.vue';
import { api, ApiError } from '../api';

const tokenKey = 'campus-enroll.admin-access-token';
const username = ref('');
const password = ref('');
const identity = ref<Awaited<ReturnType<typeof api.getAdminIdentity>> | null>(null);
const busy = ref(true);
const error = ref('');

function signOut() {
  sessionStorage.removeItem(tokenKey);
  identity.value = null;
}

async function confirmIdentity(token: string) {
  identity.value = await api.getAdminIdentity(token);
  sessionStorage.setItem(tokenKey, token);
}

async function login() {
  if (busy.value) return;
  busy.value = true;
  error.value = '';
  try {
    const token = await api.loginAdmin(username.value, password.value);
    await confirmIdentity(token.accessToken);
  } catch (failure) {
    error.value = failure instanceof ApiError && failure.status === 401
      ? '管理员账号或密码不正确'
      : '暂时无法登录，请稍后重试';
  } finally {
    password.value = '';
    busy.value = false;
  }
}

onMounted(async () => {
  try {
    const token = sessionStorage.getItem(tokenKey);
    if (token) await confirmIdentity(token);
  } catch {
    signOut();
    error.value = '无法确认管理员身份，请重新登录';
  } finally {
    busy.value = false;
  }
});
</script>

<template>
  <section class="admin-page page-container">
    <div v-if="identity" class="auth-card">
      <h1>管理员身份已确认</h1>
      <p>{{ identity.username }} · 管理员</p>
      <AdminCatalog />
      <button class="button button-secondary" type="button" @click="signOut">退出管理员登录</button>
    </div>
    <form v-else class="auth-card" @submit.prevent="login">
      <h1>管理员登录</h1>
      <label>
        管理员账号
        <input v-model.trim="username" autocomplete="username" maxlength="64" required />
      </label>
      <label>
        密码
        <input v-model="password" type="password" autocomplete="current-password" maxlength="72" required />
      </label>
      <p v-if="error" class="alert alert-danger" role="alert">{{ error }}</p>
      <button class="button button-primary" type="submit" :disabled="busy">登录</button>
    </form>
  </section>
</template>

<style scoped>
.admin-page {
  max-width: 64rem;
  padding-block: 3rem;
}
</style>
