/* 课程管理：课程、场次、课时、报名签到与考核录入 */
(function (global) {
  'use strict';

  const util = global.AdminUtil;
  const $ = util.$;
  const esc = util.escapeHtml;
  const toast = util.toast;
  const API = global.AdminApi;

  const state = {
    courses: [],
    enrollments: [],
    activeTab: 'catalog',
    editingCourseId: null,
    currentSessionCourseId: null,
    editingSessionId: null,
    currentLessonCourseId: null,
    editingLessonId: null,
    assessingId: null,
  };

  function courseById(id) {
    return state.courses.find((item) => Number(item.id) === Number(id)) || null;
  }

  function badge(text, cls) {
    return '<span class="bdg ' + (cls || 'teal') + '">' + esc(text) + '</span>';
  }

  function typeBadge(type, label) {
    return badge(label || type, type === 'OFFLINE' ? 'gold' : 'blue');
  }

  function statusBadge(status, label) {
    const cls = status === 'PUBLISHED' ? 'teal'
      : status === 'ARCHIVED' ? 'red'
      : status === 'OPEN' ? 'teal'
      : status === 'CANCELLED' ? 'red' : 'gold';
    return badge(label || status, cls);
  }

  function dateInput(value) {
    if (!value) return '';
    const text = String(value);
    return text.length >= 16 ? text.slice(0, 16) : text;
  }

  function dateOrNull(selector) {
    const value = ($(selector).value || '').trim();
    return value ? value : null;
  }

  function showError(error) {
    toast((error && error.message) || '操作失败', 'err');
  }

  async function apiGet(path) {
    return API.get(path, { silent: true });
  }

  async function apiPost(path, body) {
    return API.post(path, body, { silent: true });
  }

  async function apiPut(path, body) {
    return API.put(path, body, { silent: true });
  }

  async function apiDelete(path) {
    return API.del(path, { silent: true });
  }

  function renderCourses() {
    const body = $('#course-table tbody');
    if (!body) return;
    if (!state.courses.length) {
      body.innerHTML = '<tr><td colspan="6" class="empty-cell">暂无课程，点击右上角新增课程</td></tr>';
    } else {
      body.innerHTML = state.courses.map((course) => {
        const title = '<div class="course-admin-course-title"><strong>' + esc(course.title) + '</strong>'
          + '<em>' + esc(course.courseNo || '') + ' · 及格 ' + esc(course.passScore || 80) + ' 分</em></div>';
        const sessionText = course.type === 'OFFLINE'
          ? course.sessionCount + ' 个场次'
          : course.sessionCount + ' 个场次（线上无需场次）';
        const actions = '<div class="course-admin-row-actions">'
          + '<button class="btn ghost" data-course-action="edit" data-id="' + esc(course.id) + '" type="button">编辑</button>'
          + '<button class="btn ghost" data-course-action="sessions" data-id="' + esc(course.id) + '" type="button">场次</button>'
          + '<button class="btn ghost" data-course-action="lessons" data-id="' + esc(course.id) + '" type="button">课时</button>'
          + '<button class="btn ghost" data-course-action="enrollments" data-id="' + esc(course.id) + '" type="button">报名</button>'
          + '<button class="btn ghost" data-course-action="delete" data-id="' + esc(course.id) + '" type="button">删除</button>'
          + '</div>';
        return '<tr data-course-id="' + esc(course.id) + '">'
          + '<td>' + title + '</td>'
          + '<td>' + typeBadge(course.type, course.typeLabel) + '</td>'
          + '<td>' + esc(course.teacherName || '—') + '</td>'
          + '<td><strong>' + esc(course.lessonCount || 0) + '</strong> 个课时<br><span class="course-admin-muted">' + esc(sessionText) + '</span></td>'
          + '<td>' + statusBadge(course.status, course.statusLabel) + '</td>'
          + '<td>' + actions + '</td>'
          + '</tr>';
      }).join('');
    }
    const count = $('#course-count');
    if (count) count.textContent = '共 ' + state.courses.length + ' 门课程';
  }

  function populateCourseFilters() {
    const select = $('#course-enrollment-course-filter');
    if (!select) return;
    const current = select.value;
    select.innerHTML = '<option value="">全部课程</option>' + state.courses.map((course) =>
      '<option value="' + esc(course.id) + '">' + esc(course.title) + '</option>'
    ).join('');
    if (current) select.value = current;
  }

  async function load() {
    try {
      const courses = await apiGet('/courses');
      state.courses = Array.isArray(courses) ? courses : [];
      renderCourses();
      populateCourseFilters();
      if (state.activeTab === 'enrollments') {
        await loadEnrollments();
      }
    } catch (error) {
      showError(error);
      state.courses = [];
      renderCourses();
    }
  }

  function switchTab(tab) {
    state.activeTab = tab;
    document.querySelectorAll('.course-admin-tab').forEach((button) => {
      button.classList.toggle('active', button.dataset.courseTab === tab);
    });
    $('#course-catalog-pane')?.classList.toggle('hidden', tab !== 'catalog');
    $('#course-enrollment-pane')?.classList.toggle('hidden', tab !== 'enrollments');
    $('#course-add')?.classList.toggle('hidden', tab !== 'catalog');
    if (tab === 'enrollments') loadEnrollments();
  }

  function resetCourseForm() {
    state.editingCourseId = null;
    $('#course-edit-title').textContent = '新增课程';
    $('#course-form-title').value = '';
    $('#course-form-subtitle').value = '';
    $('#course-form-description').value = '';
    $('#course-form-type').value = 'ONLINE';
    $('#course-form-cover').value = '';
    $('#course-form-teacher').value = '';
    $('#course-form-teacher-title').value = '';
    $('#course-form-teacher-bio').value = '';
    $('#course-form-highlights').value = '';
    $('#course-form-pass-score').value = '80';
    $('#course-form-status').value = 'DRAFT';
    $('#course-form-sort').value = '0';
  }

  function openCourseModal(id) {
    resetCourseForm();
    if (id) {
      const course = courseById(id);
      if (!course) return;
      state.editingCourseId = Number(id);
      $('#course-edit-title').textContent = '编辑课程';
      $('#course-form-title').value = course.title || '';
      $('#course-form-subtitle').value = course.subtitle || '';
      $('#course-form-description').value = course.description || '';
      $('#course-form-type').value = course.type || 'ONLINE';
      $('#course-form-cover').value = course.coverUrl || '';
      $('#course-form-teacher').value = course.teacherName || '';
      $('#course-form-teacher-title').value = course.teacherTitle || '';
      $('#course-form-teacher-bio').value = course.teacherBio || '';
      $('#course-form-highlights').value = (course.highlights || []).join('\n');
      $('#course-form-pass-score').value = String(course.passScore == null ? 80 : course.passScore);
      $('#course-form-status').value = course.status || 'DRAFT';
      $('#course-form-sort').value = String(course.sortOrder || 0);
    }
    global.AdminApp.openModal('modal-course-edit');
  }

  async function saveCourse() {
    const title = ($('#course-form-title').value || '').trim();
    if (!title) {
      toast('请填写课程标题', 'err');
      return;
    }
    const payload = {
      title,
      subtitle: ($('#course-form-subtitle').value || '').trim() || null,
      description: ($('#course-form-description').value || '').trim() || null,
      courseType: $('#course-form-type').value,
      coverUrl: ($('#course-form-cover').value || '').trim() || null,
      teacherName: ($('#course-form-teacher').value || '').trim() || null,
      teacherTitle: ($('#course-form-teacher-title').value || '').trim() || null,
      teacherBio: ($('#course-form-teacher-bio').value || '').trim() || null,
      highlights: ($('#course-form-highlights').value || '').split(/\r?\n/).map((s) => s.trim()).filter(Boolean),
      passScore: Number($('#course-form-pass-score').value || 80),
      status: $('#course-form-status').value,
      sortOrder: Number($('#course-form-sort').value || 0),
    };
    try {
      if (state.editingCourseId) {
        await apiPut('/courses/' + state.editingCourseId, payload);
        toast('课程已更新', 'ok');
      } else {
        await apiPost('/courses', payload);
        toast('课程已创建', 'ok');
      }
      global.AdminApp.closeModal('modal-course-edit');
      await load();
    } catch (error) {
      showError(error);
    }
  }

  async function deleteCourse(id) {
    if (!global.confirm('确定删除这门课程吗？已有报名的课程不能删除。')) return;
    try {
      await apiDelete('/courses/' + id);
      toast('课程已删除', 'ok');
      await load();
    } catch (error) {
      showError(error);
    }
  }

  function resetSessionForm() {
    state.editingSessionId = null;
    $('#course-session-id').value = '';
    $('#course-session-city').value = '';
    $('#course-session-term').value = '';
    $('#course-session-start').value = '';
    $('#course-session-end').value = '';
    $('#course-session-address').value = '';
    $('#course-session-teacher').value = '';
    $('#course-session-capacity').value = '40';
    $('#course-session-checkin-start').value = '';
    $('#course-session-checkin-end').value = '';
    $('#course-session-status').value = 'OPEN';
    $('#course-session-sort').value = '0';
  }

  function renderSessionTable(course) {
    const body = $('#course-session-table tbody');
    if (!body) return;
    const sessions = course && Array.isArray(course.sessions) ? course.sessions : [];
    if (!sessions.length) {
      body.innerHTML = '<tr><td colspan="5" class="empty-cell">暂无场次</td></tr>';
      return;
    }
    body.innerHTML = sessions.map((session) => '<tr>'
      + '<td><strong>' + esc(session.city + ' · ' + session.term) + '</strong><br><span class="course-admin-muted">' + esc(session.address || '') + '</span></td>'
      + '<td>' + esc(util.formatDateTime(session.startAt)) + '<br><span class="course-admin-muted">至 ' + esc(util.formatDateTime(session.endAt)) + '</span></td>'
      + '<td>' + esc(session.enrolledCount) + ' / ' + esc(session.capacity) + '</td>'
      + '<td>' + statusBadge(session.status, session.statusLabel) + '</td>'
      + '<td><div class="course-admin-row-actions"><button class="btn ghost" data-session-action="edit" data-id="' + esc(session.id) + '" type="button">编辑</button><button class="btn ghost" data-session-action="delete" data-id="' + esc(session.id) + '" type="button">删除</button></div></td>'
      + '</tr>').join('');
  }

  function openSessions(courseId) {
    const course = courseById(courseId);
    if (!course) return;
    if (course.type !== 'OFFLINE') {
      toast('只有线下培训课程可以管理场次', 'warn');
      return;
    }
    state.currentSessionCourseId = Number(courseId);
    $('#course-session-title').textContent = course.title + ' · 场次';
    resetSessionForm();
    renderSessionTable(course);
    global.AdminApp.openModal('modal-course-sessions');
  }

  function fillSessionForm(session) {
    state.editingSessionId = Number(session.id);
    $('#course-session-id').value = String(session.id);
    $('#course-session-city').value = session.city || '';
    $('#course-session-term').value = session.term || '';
    $('#course-session-start').value = dateInput(session.startAt);
    $('#course-session-end').value = dateInput(session.endAt);
    $('#course-session-address').value = session.address || '';
    $('#course-session-teacher').value = session.teacherName || '';
    $('#course-session-capacity').value = String(session.capacity || 40);
    $('#course-session-checkin-start').value = dateInput(session.checkinStartAt);
    $('#course-session-checkin-end').value = dateInput(session.checkinEndAt);
    $('#course-session-status').value = session.status || 'OPEN';
    $('#course-session-sort').value = String(session.sortOrder || 0);
  }

  async function saveSession() {
    const courseId = state.currentSessionCourseId;
    if (!courseId) return;
    const payload = {
      city: ($('#course-session-city').value || '').trim(),
      term: ($('#course-session-term').value || '').trim(),
      startAt: dateOrNull('#course-session-start'),
      endAt: dateOrNull('#course-session-end'),
      address: ($('#course-session-address').value || '').trim(),
      teacherName: ($('#course-session-teacher').value || '').trim() || null,
      capacity: Number($('#course-session-capacity').value || 0),
      checkinStartAt: dateOrNull('#course-session-checkin-start'),
      checkinEndAt: dateOrNull('#course-session-checkin-end'),
      status: $('#course-session-status').value,
      sortOrder: Number($('#course-session-sort').value || 0),
    };
    if (!payload.city || !payload.term || !payload.startAt || !payload.endAt || !payload.address) {
      toast('请填写完整的场次时间、城市、期数和地址', 'err');
      return;
    }
    try {
      if (state.editingSessionId) {
        await apiPut('/courses/sessions/' + state.editingSessionId, payload);
        toast('场次已更新', 'ok');
      } else {
        await apiPost('/courses/' + courseId + '/sessions', payload);
        toast('场次已创建', 'ok');
      }
      await load();
      const course = courseById(courseId);
      renderSessionTable(course);
      resetSessionForm();
    } catch (error) {
      showError(error);
    }
  }

  async function deleteSession(id) {
    if (!global.confirm('确定删除这个场次吗？已有报名记录的场次不能删除。')) return;
    try {
      await apiDelete('/courses/sessions/' + id);
      toast('场次已删除', 'ok');
      await load();
      renderSessionTable(courseById(state.currentSessionCourseId));
    } catch (error) {
      showError(error);
    }
  }

  function resetLessonForm() {
    state.editingLessonId = null;
    $('#course-lesson-id').value = '';
    $('#course-lesson-chapter').value = '';
    $('#course-lesson-name').value = '';
    $('#course-lesson-teacher').value = '';
    $('#course-lesson-duration').value = '0';
    $('#course-lesson-source').value = 'URL';
    $('#course-lesson-sort').value = '0';
    $('#course-lesson-video-url').value = '';
    $('#course-lesson-summary').value = '';
    $('#course-lesson-preview').checked = false;
    $('#course-lesson-file').value = '';
    $('#course-lesson-upload-hint').textContent = '单文件不超过 100MB';
  }

  function renderLessonTable(course) {
    const body = $('#course-lesson-table tbody');
    if (!body) return;
    const lessons = course && Array.isArray(course.lessons) ? course.lessons : [];
    if (!lessons.length) {
      body.innerHTML = '<tr><td colspan="5" class="empty-cell">暂无课时</td></tr>';
      return;
    }
    body.innerHTML = lessons.map((lesson) => '<tr>'
      + '<td>' + esc(lesson.chapterTitle || '—') + '</td>'
      + '<td><strong>' + esc(lesson.title) + '</strong><br><span class="course-admin-muted">' + esc(lesson.videoUrl || '视频待上传') + '</span></td>'
      + '<td>' + esc(lesson.videoSourceLabel || lesson.videoSource) + '</td>'
      + '<td>' + esc(lesson.sortOrder || 0) + '</td>'
      + '<td><div class="course-admin-row-actions"><button class="btn ghost" data-lesson-action="edit" data-id="' + esc(lesson.id) + '" type="button">编辑</button><button class="btn ghost" data-lesson-action="delete" data-id="' + esc(lesson.id) + '" type="button">删除</button></div></td>'
      + '</tr>').join('');
  }

  function openLessons(courseId) {
    const course = courseById(courseId);
    if (!course) return;
    state.currentLessonCourseId = Number(courseId);
    $('#course-lesson-title').textContent = course.title + ' · 课时';
    resetLessonForm();
    renderLessonTable(course);
    global.AdminApp.openModal('modal-course-lessons');
  }

  function fillLessonForm(lesson) {
    state.editingLessonId = Number(lesson.id);
    $('#course-lesson-id').value = String(lesson.id);
    $('#course-lesson-chapter').value = lesson.chapterTitle || '';
    $('#course-lesson-name').value = lesson.title || '';
    $('#course-lesson-teacher').value = lesson.teacherName || '';
    $('#course-lesson-duration').value = String(lesson.durationSeconds || 0);
    $('#course-lesson-source').value = lesson.videoSource || 'URL';
    $('#course-lesson-sort').value = String(lesson.sortOrder || 0);
    $('#course-lesson-video-url').value = lesson.videoUrl || '';
    $('#course-lesson-summary').value = lesson.summary || '';
    $('#course-lesson-preview').checked = !!lesson.previewAllowed;
    $('#course-lesson-file').value = '';
  }

  async function uploadLessonVideo() {
    const input = $('#course-lesson-file');
    if (!input || !input.files || !input.files[0]) {
      toast('请先选择 MP4 或 WebM 视频', 'err');
      return;
    }
    const button = $('#course-lesson-upload');
    button.disabled = true;
    button.textContent = '上传中…';
    try {
      const result = await API.upload('/courses/media', input.files[0], 'file');
      $('#course-lesson-video-url').value = result.url || '';
      $('#course-lesson-source').value = 'UPLOAD';
      $('#course-lesson-upload-hint').textContent = '已上传：' + (result.url || '');
      toast('视频上传成功', 'ok');
    } catch (error) {
      showError(error);
    } finally {
      button.disabled = false;
      button.textContent = '上传视频并填入地址';
    }
  }

  async function saveLesson() {
    const courseId = state.currentLessonCourseId;
    if (!courseId) return;
    const payload = {
      chapterTitle: ($('#course-lesson-chapter').value || '').trim() || null,
      title: ($('#course-lesson-name').value || '').trim(),
      summary: ($('#course-lesson-summary').value || '').trim() || null,
      teacherName: ($('#course-lesson-teacher').value || '').trim() || null,
      durationSeconds: Number($('#course-lesson-duration').value || 0),
      videoSource: $('#course-lesson-source').value,
      videoUrl: ($('#course-lesson-video-url').value || '').trim() || null,
      coverUrl: null,
      previewAllowed: !!$('#course-lesson-preview').checked,
      sortOrder: Number($('#course-lesson-sort').value || 0),
    };
    if (!payload.title) {
      toast('请填写课时标题', 'err');
      return;
    }
    try {
      if (state.editingLessonId) {
        await apiPut('/courses/lessons/' + state.editingLessonId, payload);
        toast('课时已更新', 'ok');
      } else {
        await apiPost('/courses/' + courseId + '/lessons', payload);
        toast('课时已创建', 'ok');
      }
      await load();
      renderLessonTable(courseById(courseId));
      resetLessonForm();
    } catch (error) {
      showError(error);
    }
  }

  async function deleteLesson(id) {
    if (!global.confirm('确定删除这个课时吗？')) return;
    try {
      await apiDelete('/courses/lessons/' + id);
      toast('课时已删除', 'ok');
      await load();
      renderLessonTable(courseById(state.currentLessonCourseId));
    } catch (error) {
      showError(error);
    }
  }

  async function loadEnrollments() {
    const body = $('#course-enrollment-table tbody');
    if (body) body.innerHTML = '<tr><td colspan="7" class="empty-cell">正在加载报名…</td></tr>';
    const query = new URLSearchParams({ page: '1', pageSize: '100' });
    const courseId = $('#course-enrollment-course-filter')?.value || '';
    const status = $('#course-enrollment-status-filter')?.value || '';
    if (courseId) query.set('courseId', courseId);
    if (status) query.set('status', status);
    try {
      const data = await apiGet('/course-enrollments?' + query.toString());
      state.enrollments = Array.isArray(data && data.list) ? data.list : [];
      renderEnrollments(data && data.total);
    } catch (error) {
      state.enrollments = [];
      renderEnrollments(0);
      showError(error);
    }
  }

  function renderEnrollments(total) {
    const body = $('#course-enrollment-table tbody');
    if (!body) return;
    if (!state.enrollments.length) {
      body.innerHTML = '<tr><td colspan="7" class="empty-cell">暂无报名记录</td></tr>';
    } else {
      body.innerHTML = state.enrollments.map((item) => {
        const user = item.nickname || item.username || ('用户#' + item.userId);
        const course = item.courseTitle || ('课程#' + item.courseId);
        const session = item.sessionId ? (item.sessionCity + ' · ' + item.sessionTerm) : '线上课程';
        const checkin = item.checkedIn
          ? badge('已签到', 'teal') + '<br><span class="course-admin-muted">' + esc(util.formatDateTime(item.checkedInAt)) + '</span>'
          : '<span class="course-admin-muted">未签到</span>';
        const assessment = item.score == null
          ? '<span class="course-admin-muted">待录入</span>'
          : '<strong>' + esc(item.score) + ' 分</strong> ' + badge(item.passed ? '通过' : '未通过', item.passed ? 'teal' : 'red');
        const checkinButton = item.sessionId && !item.checkedIn
          ? '<button class="btn ghost" data-enrollment-action="checkin" data-code="' + esc(item.enrollmentNo) + '" type="button">核验签到</button>'
          : '';
        const assessButton = '<button class="btn teal" data-enrollment-action="assess" data-id="' + esc(item.id) + '" type="button">录入成绩</button>';
        return '<tr>'
          + '<td><strong>' + esc(item.enrollmentNo) + '</strong></td>'
          + '<td>' + esc(user) + '</td>'
          + '<td>' + esc(course) + '<br><span class="course-admin-muted">' + esc(session) + '</span></td>'
          + '<td>' + esc(util.formatDateTime(item.enrolledAt)) + '</td>'
          + '<td>' + checkin + '</td>'
          + '<td>' + assessment + '</td>'
          + '<td><div class="course-admin-row-actions">' + checkinButton + assessButton + '</div></td>'
          + '</tr>';
      }).join('');
    }
    const count = $('#course-enrollment-count');
    if (count) count.textContent = '共 ' + (total == null ? state.enrollments.length : total) + ' 条报名';
  }

  function openCheckin(code) {
    $('#course-checkin-code').value = code || '';
    global.AdminApp.openModal('modal-course-checkin');
  }

  async function submitCheckin() {
    const credentialCode = ($('#course-checkin-code').value || '').trim();
    if (!credentialCode) {
      toast('请输入报名凭证码', 'err');
      return;
    }
    try {
      await apiPost('/course-enrollments/check-in', { credentialCode });
      global.AdminApp.closeModal('modal-course-checkin');
      toast('签到成功', 'ok');
      await loadEnrollments();
    } catch (error) {
      showError(error);
    }
  }

  function openAssessment(id) {
    const item = state.enrollments.find((row) => Number(row.id) === Number(id));
    if (!item) return;
    state.assessingId = Number(id);
    const user = item.nickname || item.username || ('用户#' + item.userId);
    $('#course-assessment-user').textContent = user + ' · ' + item.enrollmentNo;
    $('#course-assessment-score').value = item.score == null ? '' : String(item.score);
    $('#course-assessment-comment').value = item.assessmentComment || '';
    global.AdminApp.openModal('modal-course-assessment');
  }

  async function submitAssessment() {
    if (!state.assessingId) return;
    const score = Number($('#course-assessment-score').value);
    if (!Number.isFinite(score) || score < 0 || score > 100) {
      toast('请输入 0～100 的考核分数', 'err');
      return;
    }
    try {
      await apiPut('/course-enrollments/' + state.assessingId + '/assessment', {
        score,
        comment: ($('#course-assessment-comment').value || '').trim() || null,
      });
      global.AdminApp.closeModal('modal-course-assessment');
      toast('考核结果已保存', 'ok');
      await loadEnrollments();
    } catch (error) {
      showError(error);
    }
  }

  function bind() {
    document.querySelectorAll('.course-admin-tab').forEach((button) => {
      button.addEventListener('click', () => switchTab(button.dataset.courseTab));
    });
    $('#course-refresh')?.addEventListener('click', load);
    $('#course-add')?.addEventListener('click', () => openCourseModal(null));
    $('#course-enrollment-refresh')?.addEventListener('click', loadEnrollments);
    $('#course-enrollment-course-filter')?.addEventListener('change', loadEnrollments);
    $('#course-enrollment-status-filter')?.addEventListener('change', loadEnrollments);

    $('#course-table tbody')?.addEventListener('click', (event) => {
      const button = event.target.closest('button[data-course-action]');
      if (!button) return;
      const action = button.dataset.courseAction;
      const id = Number(button.dataset.id);
      if (action === 'edit') openCourseModal(id);
      if (action === 'sessions') openSessions(id);
      if (action === 'lessons') openLessons(id);
      if (action === 'enrollments') {
        switchTab('enrollments');
        const select = $('#course-enrollment-course-filter');
        if (select) { select.value = String(id); loadEnrollments(); }
      }
      if (action === 'delete') deleteCourse(id);
    });

    $('#course-session-table tbody')?.addEventListener('click', (event) => {
      const button = event.target.closest('button[data-session-action]');
      if (!button) return;
      const action = button.dataset.sessionAction;
      const id = Number(button.dataset.id);
      if (action === 'edit') {
        const course = courseById(state.currentSessionCourseId);
        const session = (course?.sessions || []).find((item) => Number(item.id) === id);
        if (session) fillSessionForm(session);
      }
      if (action === 'delete') deleteSession(id);
    });

    $('#course-lesson-table tbody')?.addEventListener('click', (event) => {
      const button = event.target.closest('button[data-lesson-action]');
      if (!button) return;
      const action = button.dataset.lessonAction;
      const id = Number(button.dataset.id);
      if (action === 'edit') {
        const course = courseById(state.currentLessonCourseId);
        const lesson = (course?.lessons || []).find((item) => Number(item.id) === id);
        if (lesson) fillLessonForm(lesson);
      }
      if (action === 'delete') deleteLesson(id);
    });

    $('#course-enrollment-table tbody')?.addEventListener('click', (event) => {
      const button = event.target.closest('button[data-enrollment-action]');
      if (!button) return;
      if (button.dataset.enrollmentAction === 'checkin') openCheckin(button.dataset.code || '');
      if (button.dataset.enrollmentAction === 'assess') openAssessment(Number(button.dataset.id));
    });

    $('#course-form-save')?.addEventListener('click', saveCourse);
    $('#course-session-save')?.addEventListener('click', saveSession);
    $('#course-session-reset')?.addEventListener('click', resetSessionForm);
    $('#course-lesson-save')?.addEventListener('click', saveLesson);
    $('#course-lesson-reset')?.addEventListener('click', resetLessonForm);
    $('#course-lesson-upload')?.addEventListener('click', uploadLessonVideo);
    $('#course-checkin-submit')?.addEventListener('click', submitCheckin);
    $('#course-assessment-submit')?.addEventListener('click', submitAssessment);
  }

  global.AdminPages = global.AdminPages || {};
  global.AdminPages.courses = {
    init() { bind(); },
    load,
  };
})(window);
