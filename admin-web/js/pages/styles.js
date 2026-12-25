/* 创作风格：管理旧 t_skill，不改表语义；发布后用户端才可选择。 */
(function (global) {
  'use strict';
  const $ = global.AdminUtil.$;
  const esc = global.AdminUtil.escapeHtml;
  const toast = global.AdminUtil.toast;
  let rows = [];
  let editingId = null;

  function render() {
    const tbody = $('#style-table tbody');
    const keyword = ($('#style-search')?.value || '').trim().toLowerCase();
    const type = $('#style-type-filter')?.value || '';
    const list = rows.filter((item) => {
      const matchType = !type || item.type === type;
      const text = [item.name, item.code, item.scene, item.modelName]
        .filter(Boolean).join(' ').toLowerCase();
      return matchType && (!keyword || text.includes(keyword));
    });
    $('#style-summary').textContent = '共 ' + rows.length + ' 条创作风格，当前显示 ' + list.length + ' 条';
    if (!list.length) {
      tbody.innerHTML = '<tr><td colspan="8" class="empty-cell">暂无创作风格</td></tr>';
      return;
    }
    tbody.innerHTML = list.map((item) => `
      <tr>
        <td><strong>${esc(item.name)}</strong><em>${esc(item.code)}</em></td>
        <td>${esc(item.typeLabel || item.type)}</td>
        <td>${esc(item.scene || '—')}</td>
        <td>${esc(item.modelName || '—')}<em>${esc(item.provider || '')}</em></td>
        <td>${esc(item.width)}×${esc(item.height)} · step ${esc(item.steps)}</td>
        <td>${Number(item.usageCount || 0).toLocaleString('zh-CN')}</td>
        <td><span class="bdg ${item.status === 1 ? 'teal' : 'gold'}">${item.status === 1 ? '已上线' : '已下线'}</span></td>
        <td class="ops">
          <button class="op edit" data-style-action="edit" data-id="${item.id}">编辑</button>
          <button class="op" data-style-action="clone" data-id="${item.id}">复制</button>
          <button class="op ${item.status === 1 ? '' : 'edit'}" data-style-action="toggle" data-id="${item.id}">${item.status === 1 ? '下线' : '上线'}</button>
        </td>
      </tr>`).join('');
  }

  async function load() {
    try {
      const data = await global.AdminApi.get('/styles', { silent: true });
      rows = Array.isArray(data) ? data : [];
      render();
    } catch (error) {
      $('#style-table tbody').innerHTML = '<tr><td colspan="8" class="empty-cell">加载失败</td></tr>';
      toast((error && error.message) || '创作风格加载失败', 'err');
    }
  }

  function setValue(id, value) { const el = $('#' + id); if (el) el.value = value == null ? '' : value; }
  function val(id) { return ($('#' + id)?.value || '').trim(); }

  function openEditor(item) {
    editingId = item ? item.id : null;
    $('#style-dialog-title').textContent = item ? '编辑创作风格' : '新建创作风格';
    setValue('style-code', item?.code || ''); setValue('style-name', item?.name || '');
    setValue('style-type', item?.type || 'TEXT_TO_IMAGE'); setValue('style-sort', item?.sortOrder ?? 0);
    setValue('style-scene', item?.scene || ''); setValue('style-description', item?.description || '');
    setValue('style-provider', item?.provider || 'mock'); setValue('style-model', item?.modelName || '');
    setValue('style-steps', item?.steps ?? 25); setValue('style-cfg', item?.cfgScale ?? 7);
    setValue('style-width', item?.width ?? 1024); setValue('style-height', item?.height ?? 1024);
    setValue('style-prefix', item?.promptPrefix || ''); setValue('style-suffix', item?.promptSuffix || '');
    setValue('style-negative', item?.negativePrompt || ''); setValue('style-params', item?.paramsJson || '');
    global.AdminApp.openModal('modal-style');
  }

  async function save() {
    let paramsJson = val('style-params');
    if (paramsJson) {
      try { const parsed = JSON.parse(paramsJson); if (!parsed || Array.isArray(parsed) || typeof parsed !== 'object') throw new Error(); }
      catch (e) { toast('扩展参数必须是 JSON 对象', 'err'); return; }
    }
    const payload = {
      code: val('style-code'), name: val('style-name'), type: val('style-type'),
      scene: val('style-scene') || null, description: val('style-description') || null,
      provider: val('style-provider') || 'mock', modelName: val('style-model') || null,
      sampler: null, steps: Number(val('style-steps') || 0), cfgScale: Number(val('style-cfg') || 0),
      width: Number(val('style-width') || 0), height: Number(val('style-height') || 0),
      promptPrefix: val('style-prefix') || null, promptSuffix: val('style-suffix') || null,
      negativePrompt: val('style-negative') || null, paramsJson: paramsJson || null,
      coverUrl: null, sortOrder: Number(val('style-sort') || 0)
    };
    if (!payload.code || !payload.name) { toast('请填写编码和名称', 'err'); return; }
    try {
      if (editingId) await global.AdminApi.put('/styles/' + editingId, payload, { silent: true });
      else await global.AdminApi.post('/styles', payload, { silent: true });
      global.AdminApp.closeModal('modal-style');
      toast('创作风格已保存', 'ok');
      await load();
    } catch (error) { toast((error && error.message) || '保存失败', 'err'); }
  }

  function init() {
    $('#btn-style-refresh')?.addEventListener('click', load);
    $('#btn-style-add')?.addEventListener('click', () => openEditor(null));
    $('#style-search')?.addEventListener('input', render);
    $('#style-type-filter')?.addEventListener('change', render);
    $('#style-save')?.addEventListener('click', save);
    $('#style-table')?.addEventListener('click', async (event) => {
      const button = event.target.closest('[data-style-action]');
      if (!button) return;
      const id = Number(button.dataset.id);
      const item = rows.find((row) => Number(row.id) === id);
      const action = button.dataset.styleAction;
      if (action === 'edit') openEditor(item);
      if (action === 'clone') {
        try { await global.AdminApi.post('/styles/' + id + '/clone', {}, { silent: true }); toast('已复制为下线草稿', 'ok'); await load(); }
        catch (e) { toast((e && e.message) || '复制失败', 'err'); }
      }
      if (action === 'toggle') {
        try {
          await global.AdminApi.post('/styles/' + id + '/' + (item.status === 1 ? 'offline' : 'publish'), {}, { silent: true });
          await load();
        } catch (e) { toast((e && e.message) || '状态更新失败', 'err'); }
      }
    });
  }
  global.AdminPages.styles = { init, load };
})(window);
