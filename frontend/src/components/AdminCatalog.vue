<script setup lang="ts">
import {onMounted,ref} from 'vue';
import {api,request} from '../api';
import type {TeachingSection} from '../teaching';
import type {CourseOfferingDetail} from '../types';
type Course={id:number;code:string;name:string;credits:number;hours:number};
type Option={id:number;name:string};
const catalog=ref<{courses:Course[];teachers:Option[];semesters:Option[];offerings:TeachingSection[]}>({courses:[],teachers:[],semesters:[],offerings:[]});
const blank=()=>({id:0,code:'',name:'',credits:2,hours:32});
const course=ref(blank());
const section=ref({courseId:0,teacherId:0,semesterId:0,sectionNo:'01',capacity:30,day:1,start:1,end:2,firstWeek:1,lastWeek:16,location:''});
const message=ref(''),busy=ref(false);
const editing=ref<CourseOfferingDetail | null>(null);
const base='/api/v1/staff/admin/';
function token(){return sessionStorage.getItem('campus-enroll.admin-access-token')}
async function load(){catalog.value=await request(base+'catalog',{},token())}
async function save(path:string,body?:unknown,method='POST'){
  busy.value=true;message.value='';
  try {await request(base+path,{method,body:body?JSON.stringify(body):undefined},token());await load();course.value=blank();message.value='已保存';return true;}
  catch(e){message.value=e instanceof Error?e.message:'操作失败';}finally{busy.value=false;}
}
async function editOffering(id:number){
  busy.value=true;
  message.value='';
  try { editing.value=await api.getOffering(id); }
  catch(e){ message.value=e instanceof Error?e.message:'无法读取教学班'; }
  finally { busy.value=false; }
}
async function saveOffering(){
  const detail=editing.value;
  if(!detail) return;
  const {id,teacherId,capacity}=detail.offering;
  const schedules=detail.schedules.map(({id,location})=>({id,location}));
  if(await save('offerings/'+id,{teacherId,capacity,schedules},'PUT')) editing.value=null;
}
onMounted(()=>load().catch(()=>{message.value='无法加载教学数据'}));
</script>
<template><section><h2>课程管理</h2>
<ul><li v-for="c in catalog.courses" :key="c.id">{{c.code}} · {{c.name}} <button type="button" @click="course={...c}">编辑</button></li></ul>
<form class="auth-card" @submit.prevent="save(course.id?'courses/'+course.id:'courses',course,course.id?'PUT':'POST')">
<label>课程代码<input v-model="course.code" maxlength="32" required></label><label>课程名称<input v-model="course.name" maxlength="160" required></label>
<label>学分<input v-model.number="course.credits" type="number" step=".1" min=".1" required></label><label>学时<input v-model.number="course.hours" type="number" min="1" required></label>
<button :disabled="busy">{{course.id?'保存课程':'创建课程'}}</button><button v-if="course.id" type="button" @click="course=blank()">取消编辑</button></form>
<h2>教学班与选课人数</h2><p v-for="c in catalog.offerings" :key="c.id">{{c.courseName}} · {{c.sectionNo}}班 · {{c.teacherName}} · {{c.semesterName}} · {{c.status}} · {{c.selectedCount}} / {{c.capacity}}
<button v-if="c.status==='PLANNED'" :disabled="busy" @click="save('offerings/'+c.id+'/open')">开放选课</button>
<button type="button" :disabled="busy" @click="editOffering(c.id)">编辑教学班</button></p>
<form v-if="editing" class="auth-card" @submit.prevent="saveOffering">
<h3>编辑{{editing.offering.sectionNo}}班 · {{editing.offering.courseName}}</h3>
<label>编辑授课教师<select v-model.number="editing.offering.teacherId" required>
<option v-for="t in catalog.teachers" :key="t.id" :value="t.id">{{t.name}}</option>
</select></label>
<label>编辑容量<input v-model.number="editing.offering.capacity" type="number"
  :min="Math.max(1,editing.offering.selectedCount)" max="2147483647" required></label>
<label v-for="slot in editing.schedules" :key="slot.id">
  地点（星期{{slot.dayOfWeek}}，第{{slot.startSection}}–{{slot.endSection}}节，第{{slot.startWeek}}–{{slot.endWeek}}周）
  <input v-model.trim="slot.location" maxlength="128" required>
</label>
<button :disabled="busy">保存教学班</button>
<button type="button" :disabled="busy" @click="editing=null">取消编辑教学班</button>
</form>
<form v-else class="auth-card" @submit.prevent="save('offerings',section)">
<label>课程<select v-model.number="section.courseId" required><option disabled :value="0">请选择</option><option v-for="c in catalog.courses" :value="c.id" :key="c.id">{{c.name}}</option></select></label>
<label>学期<select v-model.number="section.semesterId" required><option disabled :value="0">请选择</option><option v-for="s in catalog.semesters" :value="s.id" :key="s.id">{{s.name}}</option></select></label>
<label>授课教师<select v-model.number="section.teacherId" required><option disabled :value="0">请选择</option><option v-for="t in catalog.teachers" :value="t.id" :key="t.id">{{t.name}}</option></select></label>
<label>班号<input v-model="section.sectionNo" required></label><label>容量<input v-model.number="section.capacity" type="number" min="1" required></label>
<label>星期<input v-model.number="section.day" type="number" min="1" max="7" required></label>
<label>开始节次<input v-model.number="section.start" type="number" min="1" required></label><label>结束节次<input v-model.number="section.end" type="number" :min="section.start" required></label>
<label>开始周<input v-model.number="section.firstWeek" type="number" min="1" required></label><label>结束周<input v-model.number="section.lastWeek" type="number" :min="section.firstWeek" required></label>
<label>地点<input v-model="section.location" required></label><button :disabled="busy">创建教学班</button></form><p role="status">{{message}}</p></section></template>
