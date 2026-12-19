/* MCP 接入：完整注册、发现、启停、试调用和错误状态。 */
(function (global) {
  'use strict';

  const $ = global.AdminUtil.$;
  const esc = global.AdminUtil.escapeHtml;
  const toast = global.AdminUtil.toast;

  const state = {
    servers: [],
    tools: [],
    editingId: null,
    selectedServer: null,
    invokingTool: null,
    initialized: false,
  };

  const transportLabel = {
    HTTP: 'HTTP · Streamable',
    SSE: 'SSE · 旧版兼容',
    STDIO: 'STDIO · 本地进程',
  };

  function statusBadge(status) {
    if (status === 'ONLINE') return '<span class="bdg teal">已连接</span>';
    if (status === 'ERROR') return '<span class="bdg red">异常</span>';
    return '<span class="bdg gold">待发现</span>';
  }

  function renderServers(keyword) {
    const tbody = $('#mcp-table tbody');
    if (!tbody) return;
    const text = String(keyword || '').trim().toLowerCase();
    const rows = state.servers.filter((item) => {
      if (!text) return true;
      return [item.name, item.transport, item.endpoint, item.status, item.lastError]
        .filter(Boolean)
        .some((value) => String(value).toLowerCase().includes(text));
    });
    const summary = $('#mcp-summary');
    if (summary) {
      summary.textContent =
        '共 ' + state.servers.length + ' 个 Server，'
        + state.servers.filter((item) => item.status === 'ONLINE').length + ' 个已连接';
    }
    if (!rows.length) {
      tbody.innerHTML =
        '<tr><td colspan="6" class="empty-cell">'
        + (state.servers.length ? '当前搜索条件下没有 MCP Server' : '暂无 MCP Server，点击右上角注册')
        + '</td></tr>';
      return;
    }
    tbody.innerHTML = rows.map((item) => {
      const target = item.transport === 'STDIO'
        ? (item.command || '未配置 command')
        : (item.endpoint || '未配置 endpoint');
      return `
        <tr data-server-id="${esc(item.id)}">
          <td>
            <strong>${esc(item.name || '未命名 Server')}</strong>
            <em>${esc(target)}</em>
          </td>
          <td>${esc(transportLabel[item.transport] || item.transport || '-')}</td>
          <td>${esc(item.enabledToolCount || 0)} / ${esc(item.toolCount || 0)}</td>
          <td>
            ${statusBadge(item.status)}
            ${item.protocolVersion ? `<em>${esc(item.protocolVersion)}</em>` : ''}
            ${item.lastError ? `<em class="mcp-row-error">${esc(item.lastError)}</em>` : ''}
          </td>
          <td>${esc(item.lastDiscoverAt ? global.AdminUtil.formatDateTime(item.lastDiscoverAt) : '—')}</td>
          <td class="ops">
            <button class="op" type="button" data-mcp-action="tools" data-id="${esc(item.id)}">工具</button>
            <button class="op" type="button" data-mcp-action="discover" data-id="${esc(item.id)}">发现</button>
            <button class="op edit" type="button" data-mcp-action="edit" data-id="${esc(item.id)}">编辑</button>
            <button class="op danger" type="button" data-mcp-action="delete" data-id="${esc(item.id)}">删除</button>
          </td>
        </tr>`;
    }).join('');
  }

  async function load() {
    try {
      const data = await global.AdminApi.get('/mcp/servers', { silent: true });
      state.servers = Array.isArray(data) ? data : [];
      const input = $('#mcp-search');
      renderServers(input ? input.value : '');
    } catch (error) {
      const tbody = $('#mcp-table tbody');
      if (tbody) {
        tbody.innerHTML =
          '<tr><td colspan="6" class="empty-cell">MCP 数据加载失败，请检查后端连接</td></tr>';
      }
      toast((error && error.message) || 'MCP 数据加载失败', 'err');
    }
  }

  function syncFormVisibility() {
    const transport = $('#mcp-form-transport').value;
    const stdio = transport === 'STDIO';
    $('#mcp-http-fields')?.classList.toggle('hidden', stdio);
    $('#mcp-stdio-fields')?.classList.toggle('hidden', !stdio);
    const auth = $('#mcp-form-auth-type').value;
    $('#mcp-api-key-field')?.classList.toggle('hidden', auth === 'NONE');
    const hint = $('#mcp-form-hint');
    if (hint) {
      if (stdio) {
        hint.textContent = 'STDIO 通过标准逐行 JSON-RPC 与子进程通信。命令推荐使用 JSON 字符串数组，避免跨平台引号问题。';
      } else if (transport === 'SSE') {
        hint.textContent = 'SSE 用于兼容旧版 MCP HTTP+SSE Server：先建立事件流，再向 endpoint 事件给出的消息地址 POST。';
      } else {
        hint.textContent = 'HTTP 使用标准 Streamable HTTP，地址就是 MCP Server 入口，后端不会拼接 /tools 或 /invoke。';
      }
    }
  }

  function resetForm() {
    $('#mcp-form-name').value = '';
    $('#mcp-form-transport').value = 'HTTP';
    $('#mcp-form-endpoint').value = '';
    $('#mcp-form-command').value = '';
    $('#mcp-form-env').value = '';
    $('#mcp-form-auth-type').value = 'NONE';
    $('#mcp-form-api-key').value = '';
    $('#mcp-form-api-key').placeholder = '填写 API Key';
    syncFormVisibility();
  }

  async function openEditor(id) {
    state.editingId = id ? Number(id) : null;
    if (!id) {
      resetForm();
      $('#mcp-dialog-title').textContent = '注册 MCP Server';
      $('#mcp-dialog-subtitle').textContent = '配置标准 MCP 连接，保存后自动发现工具';
      global.AdminApp.openModal('modal-mcp-server');
      return;
    }
    try {
      const detail = await global.AdminApi.get('/mcp/servers/' + id, { silent: true });
      $('#mcp-form-name').value = detail.name || '';
      $('#mcp-form-transport').value = detail.transport || 'HTTP';
      $('#mcp-form-endpoint').value = detail.endpoint || '';
      $('#mcp-form-command').value = detail.command || '';
      $('#mcp-form-env').value = detail.envJson || '';
      $('#mcp-form-auth-type').value = detail.authType === 'API_KEY' ? 'API_KEY' : 'NONE';
      $('#mcp-form-api-key').value = '';
      $('#mcp-form-api-key').placeholder = detail.apiKeyConfigured
        ? '已配置，留空表示不修改' : '填写 API Key';
      $('#mcp-dialog-title').textContent = '编辑 MCP Server';
      $('#mcp-dialog-subtitle').textContent = '修改连接后旧会话会关闭，并重新发现工具';
      syncFormVisibility();
      global.AdminApp.openModal('modal-mcp-server');
    } catch (error) {
      toast((error && error.message) || '读取 MCP Server 详情失败', 'err');
    }
  }

  function collectServer() {
    const name = $('#mcp-form-name').value.trim();
    const transport = $('#mcp-form-transport').value;
    const endpoint = $('#mcp-form-endpoint').value.trim();
    const command = $('#mcp-form-command').value.trim();
    const envJson = $('#mcp-form-env').value.trim();
    const authType = $('#mcp-form-auth-type').value;
    const apiKey = $('#mcp-form-api-key').value.trim();
    if (!name) throw new Error('请填写 MCP Server 名称');
    if (transport === 'STDIO' && !command) throw new Error('STDIO 模式必须填写启动命令');
    if (transport !== 'STDIO' && !endpoint) throw new Error('请填写 MCP endpoint');
    if (envJson) {
      try {
        const parsed = JSON.parse(envJson);
        if (!parsed || Array.isArray(parsed) || typeof parsed !== 'object') {
          throw new Error();
        }
      } catch (error) {
        throw new Error('环境变量必须是合法 JSON 对象');
      }
    }
    return {
      name,
      transport,
      endpoint: transport === 'STDIO' ? null : endpoint,
      command: transport === 'STDIO' ? command : null,
      envJson: transport === 'STDIO' && envJson ? envJson : null,
      authType,
      apiKey: apiKey || null,
    };
  }

  async function saveServer() {
    let payload;
    try {
      payload = collectServer();
    } catch (error) {
      toast(error.message, 'err');
      return;
    }
    const button = $('#mcp-form-save');
    button.disabled = true;
    button.textContent = state.editingId ? '保存中…' : '注册中…';
    let id = state.editingId;
    try {
      if (id) {
        await global.AdminApi.put('/mcp/servers/' + id, payload, { silent: true });
      } else {
        const created = await global.AdminApi.post('/mcp/servers', payload, { silent: true });
        id = created && created.id;
        if (!id) throw new Error('后端未返回新 MCP Server ID');
      }
      global.AdminApp.closeModal('modal-mcp-server');
      button.textContent = '发现工具中…';
      try {
        await global.AdminApi.post('/mcp/servers/' + id + '/discover', {}, { silent: true });
        toast('MCP Server 已保存并完成工具发现', 'ok');
      } catch (error) {
        toast('Server 已保存，但发现失败：' + ((error && error.message) || '未知错误'), 'err');
      }
      await load();
    } catch (error) {
      toast((error && error.message) || 'MCP Server 保存失败', 'err');
    } finally {
      button.disabled = false;
      button.textContent = '保存并发现';
    }
  }

  async function discoverServer(id, quiet) {
    try {
      await global.AdminApi.post('/mcp/servers/' + id + '/discover', {}, { silent: true });
      if (!quiet) toast('工具发现完成', 'ok');
      await load();
      if (state.selectedServer && Number(state.selectedServer.id) === Number(id)) {
        state.selectedServer = state.servers.find((item) => Number(item.id) === Number(id))
          || state.selectedServer;
        await loadTools();
      }
    } catch (error) {
      if (!quiet) toast((error && error.message) || 'MCP 工具发现失败', 'err');
      await load();
    }
  }

  async function deleteServer(id) {
    const item = state.servers.find((server) => Number(server.id) === Number(id));
    if (!global.confirm('确定删除 MCP Server「' + ((item && item.name) || id) + '」？其工具会同时禁用。')) {
      return;
    }
    try {
      await global.AdminApi.del('/mcp/servers/' + id, { silent: true });
      toast('MCP Server 已删除', 'ok');
      await load();
    } catch (error) {
      toast((error && error.message) || '删除 MCP Server 失败', 'err');
    }
  }

  function renderTools() {
    const tbody = $('#mcp-tools-table tbody');
    if (!tbody) return;
    if (!state.tools.length) {
      tbody.innerHTML = '<tr><td colspan="6" class="empty-cell">暂无工具，请点击“重新发现”</td></tr>';
      return;
    }
    tbody.innerHTML = state.tools.map((tool) => `
      <tr class="mcp-tool-row" data-tool-id="${esc(tool.id)}" data-enabled="${tool.enabled ? '1' : '0'}">
        <td><strong>${esc(tool.displayName || tool.toolName || '-')}</strong><em>${esc(tool.toolName || '-')}</em></td>
        <td><code>${esc(tool.toolKey || '-')}</code></td>
        <td><span class="mcp-tool-desc">${esc(tool.description || '—')}</span></td>
        <td><span class="bdg ${tool.enabled ? 'teal' : 'gold'}">${tool.enabled ? '已启用' : '已禁用'}</span></td>
        <td>${esc(tool.lastInvokedAt ? global.AdminUtil.formatDateTime(tool.lastInvokedAt) : '—')}</td>
        <td class="ops">
          <button class="op" type="button" data-tool-action="toggle" data-id="${esc(tool.id)}" data-enabled="${tool.enabled ? '1' : '0'}">${tool.enabled ? '禁用' : '启用'}</button>
          <button class="op edit" type="button" data-tool-action="invoke" data-id="${esc(tool.id)}" ${tool.enabled ? '' : 'disabled'}>试调用</button>
        </td>
      </tr>`).join('');
  }

  async function loadTools() {
    if (!state.selectedServer) return;
    const server = state.selectedServer;
    $('#mcp-tools-title').textContent = 'MCP 工具 · ' + server.name;
    $('#mcp-tools-subtitle').textContent =
      (server.status === 'ONLINE' ? '连接正常' : '当前连接异常')
      + ' · 只有启用的工具才会进入 AI 助手和统一工具库';
    try {
      const data = await global.AdminApi.get(
        '/mcp/servers/' + server.id + '/tools', { silent: true });
      state.tools = Array.isArray(data) ? data : [];
      renderTools();
    } catch (error) {
      $('#mcp-tools-table tbody').innerHTML =
        '<tr><td colspan="6" class="empty-cell">工具加载失败</td></tr>';
      toast((error && error.message) || 'MCP 工具加载失败', 'err');
    }
  }

  async function openTools(id) {
    state.selectedServer = state.servers.find((item) => Number(item.id) === Number(id)) || null;
    if (!state.selectedServer) return;
    state.tools = [];
    renderTools();
    global.AdminApp.openModal('modal-mcp-tools');
    await loadTools();
  }

  async function toggleTool(id, enabled) {
    try {
      await global.AdminApi.put(
        '/mcp/tools/' + id + '/enable',
        { enabled: !enabled },
        { silent: true },
      );
      toast(enabled ? '工具已禁用' : '工具已启用', 'ok');
      await loadTools();
      await load();
    } catch (error) {
      toast((error && error.message) || '更新 MCP 工具状态失败', 'err');
    }
  }

  function sampleParams(schemaText) {
    try {
      const schema = JSON.parse(schemaText || '{}');
      const properties = schema.properties || {};
      const required = Array.isArray(schema.required) ? schema.required : [];
      const result = {};
      required.forEach((name) => {
        const field = properties[name] || {};
        result[name] = sampleValue(name, field);
      });
      return JSON.stringify(result, null, 2);
    } catch (error) {
      return '{}';
    }
  }

  function sampleValue(name, field) {
    if (field.default !== undefined) return field.default;
    if (Array.isArray(field.examples) && field.examples.length) return field.examples[0];
    if (Array.isArray(field.enum) && field.enum.length) return field.enum[0];
    let type = field.type;
    if (!type && Array.isArray(field.anyOf)) {
      const typed = field.anyOf.find((item) => item && item.type && item.type !== 'null');
      type = typed && typed.type;
    }
    if (type === 'integer' || type === 'number') return 0;
    if (type === 'boolean') return false;
    if (type === 'array') return [];
    if (type === 'object') return {};
    const key = String(name || '').toLowerCase();
    if (key.includes('repo')) return 'modelcontextprotocol/modelcontextprotocol';
    if (key.includes('question')) return 'How does this repository implement MCP tools?';
    if (key.includes('query') || key.includes('search') || key.includes('keyword')) {
      return 'MCP protocol';
    }
    if (key.includes('prompt') || key.includes('content') || key.includes('input')) {
      return 'MCP 测试输入';
    }
    return '';
  }

  function openInvoke(id) {
    const tool = state.tools.find((item) => Number(item.id) === Number(id));
    if (!tool) return;
    state.invokingTool = tool;
    $('#mcp-invoke-title').textContent = '试调用 · ' + (tool.displayName || tool.toolName);
    let schemaText = tool.inputSchema || '{}';
    try {
      schemaText = JSON.stringify(JSON.parse(schemaText), null, 2);
    } catch (error) {
      // 原样展示非标准 Schema，便于管理员排查。
    }
    $('#mcp-invoke-schema').textContent = schemaText;
    $('#mcp-invoke-params').value = sampleParams(tool.inputSchema);
    const result = $('#mcp-invoke-result');
    result.className = 'mcp-result';
    result.textContent = '尚未调用';
    global.AdminApp.openModal('modal-mcp-invoke');
  }

  function prettyResult(text) {
    if (text === null || text === undefined) return '（无返回内容）';
    try {
      return JSON.stringify(JSON.parse(String(text)), null, 2);
    } catch (error) {
      return String(text);
    }
  }

  async function runInvoke() {
    const tool = state.invokingTool;
    if (!tool) return;
    let params;
    try {
      params = JSON.parse($('#mcp-invoke-params').value.trim() || '{}');
      if (!params || Array.isArray(params) || typeof params !== 'object') {
        throw new Error();
      }
    } catch (error) {
      toast('参数必须是合法 JSON 对象', 'err');
      return;
    }
    const button = $('#mcp-invoke-run');
    const result = $('#mcp-invoke-result');
    button.disabled = true;
    button.textContent = '调用中…';
    result.className = 'mcp-result';
    result.textContent = '正在通过 MCP 协议调用远端工具…';
    try {
      const response = await global.AdminApi.post(
        '/mcp/tools/' + tool.id + '/invoke',
        { params },
        { silent: true },
      );
      const elapsed = response && response.elapsedMs != null
        ? response.elapsedMs + 'ms' : '—';
      if (response && response.success) {
        result.className = 'mcp-result ok';
        result.textContent = '调用成功 · ' + elapsed + '\n\n' + prettyResult(response.result);
      } else {
        result.className = 'mcp-result err';
        result.textContent = '调用失败 · ' + elapsed + '\n\n'
          + ((response && response.errorMessage) || '远端工具返回错误');
      }
      await loadTools();
      await load();
    } catch (error) {
      result.className = 'mcp-result err';
      result.textContent = '调用失败\n\n' + ((error && error.message) || '未知错误');
    } finally {
      button.disabled = false;
      button.textContent = '测试调用';
    }
  }

  function bind() {
    if (state.initialized) return;
    state.initialized = true;
    const search = $('#mcp-search');
    if (search) {
      search.addEventListener('input', () => renderServers(search.value));
    }
    $('#btn-mcp-refresh')?.addEventListener('click', load);
    $('#btn-mcp-add')?.addEventListener('click', () => openEditor(null));
    $('#mcp-form-transport')?.addEventListener('change', syncFormVisibility);
    $('#mcp-form-auth-type')?.addEventListener('change', syncFormVisibility);
    $('#mcp-form-save')?.addEventListener('click', saveServer);
    $('#mcp-table')?.addEventListener('click', (event) => {
      const button = event.target.closest('[data-mcp-action]');
      if (!button) return;
      const id = Number(button.dataset.id);
      const action = button.dataset.mcpAction;
      if (action === 'tools') openTools(id);
      if (action === 'discover') discoverServer(id, false);
      if (action === 'edit') openEditor(id);
      if (action === 'delete') deleteServer(id);
    });
    $('#mcp-tools-refresh')?.addEventListener('click', loadTools);
    $('#mcp-tools-discover')?.addEventListener('click', () => {
      if (state.selectedServer) discoverServer(state.selectedServer.id, false);
    });
    $('#mcp-tools-table')?.addEventListener('click', (event) => {
      const button = event.target.closest('[data-tool-action]');
      if (button) {
        if (button.disabled) return;
        const id = Number(button.dataset.id);
        if (button.dataset.toolAction === 'toggle') {
          toggleTool(id, button.dataset.enabled === '1');
        }
        if (button.dataset.toolAction === 'invoke') openInvoke(id);
        return;
      }
      if (event.target.closest('button, a, input, textarea, select')) return;
      const row = event.target.closest('tr[data-tool-id]');
      if (row && row.dataset.enabled === '1') openInvoke(Number(row.dataset.toolId));
    });
    $('#mcp-invoke-run')?.addEventListener('click', runInvoke);
  }

  function init() {
    bind();
    syncFormVisibility();
  }

  global.AdminPages.mcp = { init, load, state };
})(window);
