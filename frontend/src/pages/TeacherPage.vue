<script setup lang="ts">
import { ref,onMounted } from 'vue';
import {request} from '../api';
import type {TokenResponse} from '../types';
import type {TeachingSection} from '../teaching';
const key='campus-enroll.teacher-token';
const token=ref(sessionStorage.getItem(key));
const username=ref(''), password=ref(''), error=ref('');
const classes=ref<TeachingSection[]>([]);
const roster=ref<{studentNo:string;name:string}[]>([]);
const current=ref<number|null>(null);
const busy=ref(false);
function logout(){sessionStorage.removeItem(key);token.value=null;classes.value=[];current.value=null;roster.value=[];}
async function load(login=false){
  busy.value=true; error.value='';
  try {
    if(login) token.value=(await request<TokenResponse>('/api/v1/auth/teacher/login',{method:'POST',body:JSON.stringify({username:username.value,password:password.value})},null)).accessToken;
    classes.value=await request('/api/v1/staff/teacher/offerings',{},token.value);
    sessionStorage.setItem(key,token.value!);
  } catch { logout(); error.value='无法登录或读取授课班级'; }
  finally { password.value='';busy.value=false; }
}
async function view(id:number){
  busy.value=true;current.value=null;error.value='';
  try { roster.value=await request('/api/v1/staff/teacher/offerings/'+id+'/roster',{},token.value);current.value=id; }
  catch { error.value='无法读取学生名单'; } finally { busy.value=false; }
}
onMounted(()=>{if(token.value)void load()});
</script>
<template><section class="page-container content-section"><h1>教师工作台</h1>
<form v-if="!token" class="auth-card" @submit.prevent="load(true)">
<label>教师账号<input v-model="username" autocomplete="username" required></label>
<label>密码<input v-model="password" type="password" autocomplete="current-password" required></label>
<button class="button button-primary" :disabled="busy">登录</button></form>
<template v-else><button class="button button-secondary" :disabled="busy" @click="logout">退出教师登录</button>
<p v-if="busy">正在读取…</p><p v-else-if="!classes.length">暂无授课班级</p>
<article v-for="c in classes" :key="c.id" class="offering-card"><h2>{{c.courseName}} · {{c.sectionNo}}班</h2>
<p>{{c.semesterName}} · {{c.status}} · 已选 {{c.selectedCount}} / {{c.capacity}} 人</p>
<button class="button button-secondary" :disabled="busy" @click="view(c.id)">学生名单</button>
<div v-if="current===c.id"><p>名单共 {{roster.length}} 人</p><p v-for="s in roster" :key="s.studentNo">{{s.studentNo}} · {{s.name}}</p></div></article></template>
<p v-if="error" role="alert">{{error}}</p></section></template>
