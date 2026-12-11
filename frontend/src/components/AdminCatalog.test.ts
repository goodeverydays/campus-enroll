import { flushPromises, mount } from '@vue/test-utils';
import { expect, it, vi } from 'vitest';
import { api, request } from '../api';
import AdminCatalog from './AdminCatalog.vue';

vi.mock('../api', () => ({ api: { getOffering: vi.fn() }, request: vi.fn() }));

it('edits the teacher, capacity and individual locations of an existing offering', async () => {
  sessionStorage.setItem('campus-enroll.admin-access-token', 'admin-fixture');
  const course = { id: 10, name: '课程' };
  const offering = {
    id: 5, courseId: 10, courseCode: 'QA', courseName: course.name, semesterId: 1,
    semesterName: '学期', teacherId: 1, teacherName: '教师甲', sectionNo: '02',
    capacity: 10, selectedCount: 2, remainingCount: 8, status: 'OPEN',
  };
  const catalog = { courses: [course], teachers: [{ id: 1, name: '教师甲' }, { id: 2, name: '教师乙' }],
    semesters: [{ id: 1, name: '学期' }], offerings: [offering] };
  vi.mocked(api.getOffering).mockResolvedValue({
    offering,
    schedules: [
      { id: 6, dayOfWeek: 1, startSection: 1, endSection: 2, location: 'A', startWeek: 1, endWeek: 16 },
      { id: 7, dayOfWeek: 2, startSection: 3, endSection: 4, location: 'B', startWeek: 1, endWeek: 16 },
    ],
  });
  vi.mocked(request).mockResolvedValueOnce(catalog).mockRejectedValueOnce(new Error('容量不能低于已选人数'))
    .mockResolvedValueOnce(true).mockResolvedValueOnce(catalog);
  const wrapper = mount(AdminCatalog);
  try {
    await flushPromises();
    const button = wrapper.findAll('button').find(item => item.text() === '编辑教学班');
    await button!.trigger('click');
    await flushPromises();

    const form = wrapper.findAll('form').find(item => item.text().includes('保存教学班'))!;
    await form.get('select').setValue('2');
    const capacity = form.get('input[type=number]');
    expect(capacity.attributes('min')).toBe('2');
    await capacity.setValue('3');
    await form.get('input[maxlength="128"]').setValue('新地点');
    await form.trigger('submit');
    await flushPromises();
    expect(wrapper.get('[role=status]').text()).toBe('容量不能低于已选人数');
    expect(form.exists()).toBe(true);
    expect(request).toHaveBeenLastCalledWith('/api/v1/staff/admin/offerings/5', {
      method: 'PUT',
      body: JSON.stringify({ teacherId: 2, capacity: 3, schedules: [{ id: 6, location: '新地点' }, { id: 7, location: 'B' }] }),
    }, 'admin-fixture');

    await form.trigger('submit');
    await flushPromises();
    expect(wrapper.get('[role=status]').text()).toBe('已保存');
    expect(wrapper.text()).not.toContain('保存教学班');
  } finally {
    wrapper.unmount();
    sessionStorage.clear();
  }
});
