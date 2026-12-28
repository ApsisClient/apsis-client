const { contextBridge, ipcRenderer } = require('electron');

const call = async (channel, ...args) => {
  const res = await ipcRenderer.invoke(channel, ...args);
  if (!res.ok) {
    const err = new Error(res.error);
    err.status = res.status;
    err.reason = res.reason;
    throw err;
  }
  return res.data;
};

const on = (channel) => (cb) => {
  const listener = (_e, payload) => cb(payload);
  ipcRenderer.on(channel, listener);
  return () => ipcRenderer.removeListener(channel, listener);
};

contextBridge.exposeInMainWorld('companion', {
  config: {
    get: () => call('config:get'),
    set: (patch) => call('config:set', patch),
    setClientId: (id) => call('config:setClientId', id),
  },
  versions: {
    list: () => call('versions:list'),
    loaders: (mc) => call('versions:loaders', mc),
    loaderBuilds: (mc, loader) => call('versions:loaderBuilds', mc, loader),
  },
  profiles: {
    list: () => call('profiles:list'),
    create: (patch) => call('profiles:create', patch),
    update: (id, patch) => call('profiles:update', id, patch),
    remove: (id) => call('profiles:delete', id),
    openFolder: (id) => call('profiles:openFolder', id),
  },
  game: {
    launch: (id, opts) => call('game:launch', id, opts),
    stop: (id) => call('game:stop', id),
    status: () => call('game:status'),
    log: (id) => call('game:log', id),
    onProgress: on('game:progress'),
    onNotice: on('game:notice'),
    onStarted: on('game:started'),
    onExited: on('game:exited'),
    onLog: on('game:log'),
  },
  java: { list: () => call('java:list') },
  perf: { status: (id) => call('perf:status', id) },
  lunar: {
    scan: () => call('lunar:scan'),
    last: () => call('lunar:last'),
    import: () => call('lunar:import'),
  },
  clientmods: {
    status: (id) => call('clientmods:status', id),
    set: (id, on) => call('clientmods:set', id, on),
  },
  apsisMods: {
    list: (id) => call('apsismods:list', id),
    set: (id, moduleId, on) => call('apsismods:set', id, moduleId, on),
  },
  lunarMods: {
    plan: (id) => call('lunarmods:plan', id),
    copy: (id, keys) => call('lunarmods:copy', id, keys),
    settings: (name) => call('lunarmods:settings', name),
    apply: (id, name, moduleIds) => call('lunarmods:apply', id, name, moduleIds),
  },
  mods: {
    preset: (loader) => call('mods:preset', loader),
    fpsStack: (id) => call('mods:fpsStack', id),
    folder: (id) => call('mods:folder', id),
    installPreset: (id) => call('mods:installPreset', id),
    install: (id, project) => call('mods:install', id, project),
    search: (id, q) => call('mods:search', id, q),
    remove: (id, projectId) => call('mods:remove', id, projectId),
    openFolder: (id) => call('mods:openFolder', id),
    optifinePage: () => call('mods:optifinePage'),
    installed: (id) => call('mods:installed', id),
    setEnabled: (id, file, on) => call('mods:setEnabled', id, file, on),
    trash: (id, file) => call('mods:trash', id, file),
  },
  account: {
    status: () => call('account:status'),
    login: () => call('account:login'),
    setActive: (uuid) => call('account:setActive', uuid),
    logout: (uuid) => call('account:logout', uuid),
    unlock: () => call('account:unlock'),
    onChanged: on('account:changed'),
  },
  spotify: {
    status: () => call('spotify:status'),
    state: () => call('spotify:state'),
    login: () => call('spotify:login'),
    logout: () => call('spotify:logout'),
    command: (name, arg) => call('spotify:command', name, arg),
    playlists: () => call('spotify:playlists'),
    liked: (offset) => call('spotify:liked', offset),
    search: (query) => call('spotify:search', query),
    openApp: () => call('spotify:openApp'),
    openUrl: (url) => call('spotify:openUrl', url),
    onState: on('spotify:state'),
    onStatus: on('spotify:status'),
    onError: on('spotify:error'),
    onNotice: on('spotify:notice'),
  },
  bedrock: {
    state: () => call('bedrock:state'),
    refresh: () => call('bedrock:refresh'),
    setup: () => call('bedrock:setup'),
    storeSignIn: () => call('bedrock:storeSignIn'),
    xboxSignIn: () => call('bedrock:xboxSignIn'),
    codePage: () => call('bedrock:codePage'),
    signOut: (kind) => call('bedrock:signOut', kind),
    install: (version) => call('bedrock:install', version),
    remove: (version) => call('bedrock:remove', version),
    pin: (version, on) => call('bedrock:pin', version, on),
    cancel: () => call('bedrock:cancel'),
    play: (version) => call('bedrock:play', version),
    stop: () => call('bedrock:stop'),
    setRetina: (on) => call('bedrock:retina', on),
    reopen: (on) => call('bedrock:reopen', on),
    closeMenu: () => call('bedrock:closeMenu'),
    customise: (id, value) => call('bedrock:customise', id, value),
    pickingKey: (on) => call('bedrock:pickingKey', on),
    setKey: (id, key) => call('bedrock:setKey', id, key),
    folder: (kind) => call('bedrock:folder', kind),
    onState: on('bedrock:state'),
    onNotice: on('bedrock:notice'),
  },
  friends: {
    state: () => call('friends:state'),
    join: () => call('friends:join'),
    add: (handle) => call('friends:add', handle),
    accept: (id) => call('friends:accept', id),
    remove: (id) => call('friends:remove', id),
    open: (id) => call('friends:open', id),
    close: () => call('friends:close'),
    send: (id, text) => call('friends:send', id, text),
    setHideServer: (on) => call('friends:hideServer', on),
    onState: on('friends:state'),
    onChat: on('friends:chat'),
    onShow: on('friends:show'),
  },
  discord: {
    status: () => call('discord:status'),
    voice: () => call('discord:voice'),
    set: (patch) => call('discord:set', patch),
    authorize: () => call('discord:authorize'),
    disconnectVoice: () => call('discord:disconnectVoice'),
    mute: () => call('discord:mute'),
    deafen: () => call('discord:deafen'),
    volume: (userId, v) => call('discord:volume', userId, v),
    openPortal: () => call('discord:openPortal'),
    onStatus: on('discord:status'),
    onVoice: on('discord:voice'),
  },
  updates: {
    state: () => call('update:state'),
    check: () => call('update:check'),
    install: () => call('update:install'),
    onState: on('update:state'),
  },
  hud: {
    toggle: (force) => call('hud:toggle', force),
    visible: () => call('hud:visible'),
    onVisibility: on('hud:visibility'),
  },
});
