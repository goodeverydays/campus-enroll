import { createRouter, createWebHistory } from 'vue-router';
import { rememberCatalog } from './catalogLocation';
import { useSession } from './session';
import CoursesPage from './pages/CoursesPage.vue';
import CourseDetailPage from './pages/CourseDetailPage.vue';
import AdminPage from './pages/AdminPage.vue';
import LoginPage from './pages/LoginPage.vue';
import MyEnrollmentsPage from './pages/MyEnrollmentsPage.vue';
import NotFoundPage from './pages/NotFoundPage.vue';

export const router = createRouter({
  history: createWebHistory(),
  scrollBehavior: () => ({ top: 0 }),
  routes: [
    { path: '/', redirect: '/courses' },
    { path: '/teacher', component: () => import('./pages/TeacherPage.vue') },
    { path: '/admin', component: AdminPage },
    { path: '/login', component: LoginPage },
    { path: '/register', component: () => import('./pages/RegisterPage.vue') },
    { path: '/sso', component: LoginPage },
    { path: '/courses', component: CoursesPage },
    { path: '/courses/:courseId', component: CourseDetailPage },
    { path: '/timetable', component: () => import('./pages/TimetablePage.vue'), meta: { requiresAuth: true } },
    { path: '/my-enrollments', component: MyEnrollmentsPage, meta: { requiresAuth: true } },
    { path: '/:pathMatch(.*)*', component: NotFoundPage },
  ],
});

router.beforeEach((to) => {
  const { authenticated } = useSession();
  if (to.meta.requiresAuth && !authenticated.value) {
    return { path: '/login', query: { redirect: to.fullPath } };
  }
  if (['/login', '/register'].includes(to.path) && authenticated.value) {
    return '/courses';
  }
  return true;
});

router.afterEach((to, _, failure) => {
  if (!failure && to.path === '/courses') rememberCatalog(to.query);
});
