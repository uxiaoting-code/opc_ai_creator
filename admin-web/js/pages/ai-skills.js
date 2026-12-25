/* 新 Agent Skill：版本化 Instructions + Manifest + 工具/动作白名单。 */
(function (global) {
  'use strict';
  const $ = global.AdminUtil.$;
  const esc = global.AdminUtil.escapeHtml;
  const toast = global.AdminUtil.toast;
  let rows = [];
  let editingId = null;

  function render() {
    const tbody = $('#ai-skill-table tbody');
    $('#ai-skill-summary').textContent = '共 ' + rows.length + ' 个 Agent Skill';
    if (!rows.length) {
      tbody.innerHTML = '<tr><td colspan="6" class="empty-cell">暂无 AI 技能</td></tr>';
      return;
    }
    tbody.innerHTML = rows.map((item) => `
      <tr>
        <td><strong>${esc(item.icon || '✨')} ${esc(item.name)}</strong><em>${esc(item.code)} · ${esc(item.description || '')}</em></td>
        <td>${esc(item.category)}</td>
        <td>${item.publishedVersion ? `线上 v${esc(item.publishedVersion)}` : '未发布'}${item.version && item.version !== item.publishedVersion ? `<em> · 草稿 v${esc(item.version)}</em>` : ''}</td>
        <td><span class="bdg ${item.status === 'PUBLISHED' ? 'teal' : item.status === 'DRAFT' ? 'gold' : 'red'}">${item.status === 'PUBLISHED' ? (item.publishedVersion && item.version !== item.publishedVersion ? '已发布 + 新草稿' : '已发布') : item.status === 'DRAFT' ? '草稿' : '已下线'}</span></td>
        <td>${esc(global.AdminUtil.formatDateTime(item.updatedAt))}</td>
        <td class="ops">
          <button class="op edit" data-ai-skill-action="edit" data-id="${item.id}">编辑</button>
          <button class="op ${item.status === 'PUBLISHED' ? '' : 'edit'}" data-ai-skill-action="toggle" data-id="${item.id}">${item.status === 'PUBLISHED' ? '下线' : '发布'}</button>
        </td>
      </tr>`).join('');
  }

  async function load() {
    try {
      const data = await global.AdminApi.get('/ai-skills', { silent: true });
      rows = Array.isArray(data) ? data : [];
      render();
    } catch (error) {
      $('#ai-skill-table tbody').innerHTML = '<tr><td colspan="6" class="empty-cell">加载失败</td></tr>';
      toast((error && error.message) || 'AI 技能加载失败', 'err');
    }
  }
  const val = (id) => ($('#' + id)?.value || '').trim();
  const set = (id, v) => { const el = $('#' + id); if (el) el.value = v == null ? '' : String(v); };

  function openEditor(item) {
    editingId = item ? item.id : null;
    $('#ai-skill-dialog-title').textContent = item ? '编辑 AI 技能（保存为新版本）' : '新建 AI 技能';
    set('ai-skill-code', item?.code || ''); set('ai-skill-name', item?.name || '');
    set('ai-skill-category', item?.category || 'CREATION'); set('ai-skill-icon', item?.icon || '✨');
    set('ai-skill-description', item?.description || ''); set('ai-skill-instructions', item?.instructionsMd || '');
    let manifest = item?.manifestJson || '{\n  "allowedTools": [],\n  "allowedStyles": [],\n  "allowedActions": [],\n  "maxRounds": 6,\n  "timeoutSeconds": 60\n}';
    try { manifest = JSON.stringify(JSON.parse(manifest), null, 2); } catch (e) {}
    set('ai-skill-manifest', manifest); set('ai-skill-change-note', item?.changeNote || '');
    global.AdminApp.openModal('modal-ai-skill');
  }

  async function save() {
    let manifest;
    try { manifest = JSON.parse(val('ai-skill-manifest')); if (!manifest || Array.isArray(manifest) || typeof manifest !== 'object') throw new Error(); }
    catch (e) { toast('Manifest 必须是合法 JSON 对象', 'err'); return; }
    const payload = {
      code: val('ai-skill-code'), name: val('ai-skill-name'), category: val('ai-skill-category'),
      description: val('ai-skill-description') || null, icon: val('ai-skill-icon') || null,
      instructionsMd: val('ai-skill-instructions'), manifest, changeNote: val('ai-skill-change-note') || null
    };
    if (!payload.code || !payload.name || !payload.instructionsMd) { toast('请填写编码、名称和 Instructions', 'err'); return; }
    try {
      if (editingId) await global.AdminApi.put('/ai-skills/' + editingId, payload, { silent: true });
      else await global.AdminApi.post('/ai-skills', payload, { silent: true });
      global.AdminApp.closeModal('modal-ai-skill'); toast('AI 技能已保存为草稿', 'ok'); await load();
    } catch (error) { toast((error && error.message) || '保存失败', 'err'); }
  }

  function init() {
    $('#btn-ai-skill-refresh')?.addEventListener('click', load);
    $('#btn-ai-skill-add')?.addEventListener('click', () => openEditor(null));
    $('#ai-skill-save')?.addEventListener('click', save);
    $('#ai-skill-table')?.addEventListener('click', async (event) => {
      const button = event.target.closest('[data-ai-skill-action]');
      if (!button) return;
      const id = Number(button.dataset.id);
      const item = rows.find((row) => Number(row.id) === id);
      if (button.dataset.aiSkillAction === 'edit') openEditor(item);
      if (button.dataset.aiSkillAction === 'toggle') {
        try {
          await global.AdminApi.post('/ai-skills/' + id + '/' + (item.status === 'PUBLISHED' ? 'offline' : 'publish'), {}, { silent: true });
          toast(item.status === 'PUBLISHED' ? '技能已下线' : '技能已发布', 'ok'); await load();
        } catch (e) { toast((e && e.message) || '状态更新失败', 'err'); }
      }
    });
  }
  global.AdminPages['ai-skills'] = { init, load };
})(window);
