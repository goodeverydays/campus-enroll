<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useSession } from './session';
import { catalogQuery, rememberedCatalog } from './catalogLocation';

const router = useRouter();
const route = useRoute();
const session = useSession();
const collapsed = ref(false);
const drawerOpen = ref(false);
const studentView = computed(() => session.authenticated.value &&
  (/^\/courses(?:\/|$)/.test(route.path) || ['/my-enrollments', '/timetable'].includes(route.path)));
const catalog = computed(() => ({ path: '/courses', query: catalogQuery(rememberedCatalog.value) }));
const links = computed(() => [
  { to: catalog.value, name: '选课中心' },
  { to: { path: '/my-enrollments' }, name: '我的课程' },
  { to: { path: '/timetable' }, name: '周课表' },
]);

watch(() => route.fullPath, () => { drawerOpen.value = false; });

function logout() {
  session.signOut();
  drawerOpen.value = false;
  void router.push('/courses');
}
</script>

<template>
  <div class="app-shell">
    <header class="site-header" :class="{ 'workspace-toolbar': studentView }">
      <button v-if="studentView" class="button workspace-drawer-toggle" type="button"
        aria-controls="student-sidebar" :aria-expanded="drawerOpen" @click="drawerOpen = !drawerOpen">菜单</button>
      <RouterLink class="brand" :to="studentView ? catalog : '/courses'" aria-label="CampusEnroll 首页">
        <span class="brand-mark">CE</span>
        <span><strong>CampusEnroll</strong><small>{{ studentView ? '学生工作区' : '智慧选课中心' }}</small></span>
      </RouterLink>
      <nav v-if="!studentView" class="main-nav" aria-label="主导航">
        <RouterLink to="/courses">课程广场</RouterLink>
        <RouterLink to="/teacher">教师工作台</RouterLink>
        <RouterLink to="/admin">管理员入口</RouterLink>
      </nav>
      <div class="account-area">
        <div v-if="session.state.profile" class="student-summary">
          <span class="student-avatar">{{ session.state.profile.name.slice(0, 1) }}</span>
          <span><strong>{{ session.state.profile.name }}</strong><small>{{ session.state.profile.studentNo }}</small></span>
          <button class="text-button" type="button" @click="logout">退出</button>
        </div>
        <RouterLink v-else class="button button-secondary button-small" to="/login">登录选课</RouterLink>
      </div>
    </header>
    <div v-if="studentView" class="workspace" :class="{ 'workspace-collapsed': collapsed }"
      @keydown.esc="drawerOpen = false">
      <button v-if="drawerOpen" class="workspace-shade" type="button" aria-label="关闭菜单" @click="drawerOpen = false"></button>
      <aside id="student-sidebar" class="workspace-sidebar" :class="{ 'workspace-sidebar-open': drawerOpen }">
        <button class="button workspace-collapse" type="button" aria-controls="student-navigation"
          :aria-expanded="!collapsed" @click="collapsed = !collapsed">{{ collapsed ? '展开侧栏' : '收起侧栏' }}</button>
        <nav id="student-navigation" aria-label="学生侧栏" class="workspace-side-links">
          <RouterLink v-for="link in links" :key="link.name" :to="link.to" @click="drawerOpen = false">{{ link.name }}</RouterLink>
        </nav>
      </aside>
      <main class="workspace-content">
        <nav aria-label="学生标签" class="workspace-tabs">
          <RouterLink v-for="link in links" :key="link.name" :to="link.to">{{ link.name }}</RouterLink>
        </nav>
        <RouterView :key="route.path" />
      </main>
    </div>
    <main v-else>
      <RouterView :key="route.path" />
    </main>
    <footer class="site-footer">
      <span>CampusEnroll · 遗留教务系统增量式现代化</span>
      <span>所有业务请求统一经由 API Gateway</span>
    </footer>
  </div>
</template>
