'use strict';

/**
 * HolzynActor 桌面端主进程（Electron）。
 *
 * 职责：
 *  1. 作为 sidecar 启动内置后端（随包裁剪 JRE + Spring Boot fat jar），数据目录固定在
 *     %LOCALAPPDATA%\HolzynActor（首次运行自动注入示例世界「浮生小镇 · 青屿镇」）；
 *  2. 后端就绪后，用 Chromium 内核打开应用窗口（http://127.0.0.1:<随机空闲端口>），
 *     即「双击 exe → 弹出应用窗口」的桌面体验；窗口**无边框 + 16:9**（基准逻辑尺寸 1280×720，
 *     见 window-geometry.js）：标题栏由前端顶栏自绘（拖拽区 + 最小化/最大化/关闭三键），
 *     每次打开都按 1280×720 开、屏幕装不下时等比缩小，拖拽缩放时保持 16:9；
 *     开发者控制台独立窗口走**同一套几何规则**（同基准、同比例、同最小档）；
 *  3. 关闭窗口 → 停掉后端子进程 → 退出应用（单实例锁防重复启动）。
 *  4. Updates:
 *     - The own-site source decides availability and notes; electron-updater keeps downloading
 *       and installing from its existing release manifest.
 *     - Install order: stop backend, back up data and uploads, then quitAndInstall.
 *     - A failed post-update start restores the pre-update backup and offers a manual reinstall.
 *
 * 目录布局（打包后）：
 *   <app>/resources/backend/holzyn-actor.jar   后端 fat jar
 *   <app>/resources/runtime/                    裁剪 JRE（jlink 生成，62MB）
 *   数据：%LOCALAPPDATA%\HolzynActor\{data,uploads,logs,backups,updater}
 */

const { app, BrowserWindow, dialog, shell, ipcMain, clipboard, Tray, Menu, nativeImage, screen, session } = require('electron');
const { spawn } = require('child_process');
const net = require('net');
const path = require('path');
const fs = require('fs');
const windowGeometry = require('./window-geometry');
const i18n = require('./i18n');

const APP_NAME = 'HolzynActor';
const APP_ID = 'com.holzyn.actor'; // 与 desktop/package.json build.appId 一致（AUMID/托盘/通知）
const JAR_FILE = 'holzyn-actor.jar';
const BOOT_TIMEOUT_MS = 120_000; // 首次启动含示例世界注入，放宽到 120s
const BACKUP_KEEP = 3;            // 更新前备份滚动保留份数

// ---- 主窗口形态：无边框 + 16:9 沉浸式（UI 设计基准 1280×720，见 window-geometry.js 与设计文档）----
// 无边框（frame:false）后，原生标题栏与三个系统按钮都不再绘制，由渲染进程的顶栏承担：
// 顶栏是拖拽区（-webkit-app-region: drag），右侧自绘「最小化 / 最大化 / 关闭」控件（WindowControls.vue），
// 通过下面的 holzyn:window:* IPC 回到主进程执行真实窗口操作。thickFrame 保留 Windows 的
// 阴影与边框热区（无可见边框，但可以拖拽缩放、可以贴边分屏）。
const WINDOW_ASPECT_RATIO = windowGeometry.ASPECT_RATIO;
const WINDOW_BASE_WIDTH = windowGeometry.BASE_WIDTH;
const WINDOW_BASE_HEIGHT = windowGeometry.BASE_HEIGHT;
const WINDOW_MIN_WIDTH = windowGeometry.MIN_WIDTH;
const WINDOW_MIN_HEIGHT = windowGeometry.MIN_HEIGHT;

// ---- 启动闪屏（IDEA 式：点击快捷方式立即弹出等待弹窗，消除「点击 → 界面打开」的空窗期）----
const SPLASH_HTML = 'splash.html';
const SPLASH_PRELOAD = 'splash-preload.js';
// 启动闪屏：尺寸一比一复刻 IntelliJ IDEA 2025.2 真实启动画面 splash.png（640×400，16:10）
const SPLASH_WIDTH = 640;
const SPLASH_HEIGHT = 400;
const SPLASH_CLOSE_DELAY_MS = 340; // 闪屏淡出后再销毁
// 退出过渡延迟：真实关闭耗时 <300ms 时完全不显示遮罩（研究结论：<300ms 的加载态会被当成卡顿闪烁；
// 300ms 后才浮出「正在关闭」），修掉 JVM 不退出后正常路径约 0.4s，只有异常路径才看得到遮罩。
const CLOSE_OVERLAY_DELAY_MS = 300;

/** Splash phase values are translation keys, resolved when a state is sent. */
const SPLASH_PHASE = {
  prepare: 'splash.phase.prepare',
  boot: 'splash.phase.boot',
  data: 'splash.phase.data',
  ui: 'splash.phase.ui',
  done: 'splash.phase.done',
};

/**
 * 后端启动阶段：按后端控制台日志特征串命中 → 推进闪屏进度，并补一条启动日志。
 *
 * <p>`log` 是给用户看的一行事实（「校验世界数据库」），不是后端原始日志行——
 * 后端控制台里混着路由、线程池、SQL 之类与用户无关的内容，原样滚屏只会变成噪音。</p>
 */
const BOOT_STAGES = [
  { key: 'db',     re: /\[数据库\]/,   phase: 'data', logKey: 'splash.log.db', span: [18, 32] },
  { key: 'demo',   re: /\[示例世界\]/, phase: 'data', logKey: 'splash.log.demo', span: [34, 46] },
  { key: 'ai',     re: /\[SpringAI\]/, phase: 'data', logKey: 'splash.log.ai', span: [48, 62] },
  { key: 'clock',  re: /\[世界时钟\]|Tomcat started|Started .*Application/, phase: 'data', logKey: 'splash.log.clock', span: [64, 76] },
  { key: 'engine', re: /\[世界引擎\]/, phase: 'data', logKey: 'splash.log.engine', span: [78, 88] },
];
// ---- 调试支持：设置 HOLZYN_DESKTOP_DEBUG_PORT=9333 时开启 CDP（自动化验证/远程调试用，正常使用不设置）----
if (process.env.HOLZYN_DESKTOP_DEBUG_PORT) {
  app.commandLine.appendSwitch('remote-debugging-port', process.env.HOLZYN_DESKTOP_DEBUG_PORT);
}

// ---- electron-updater（打包模式必须；开发模式经 dev-app-update.yml 联调）----
let autoUpdater = null;
try {
  autoUpdater = require('electron-updater').autoUpdater;
} catch (_) {
  autoUpdater = null;
}

// ---- 单实例锁（微信式：重复点击聚焦已有窗口）----
if (!app.requestSingleInstanceLock()) {
  app.quit();
} else {
  main();
}

function main() {
  let win = null;
  // 开发者控制台独立窗口（单例）：非模态、跟随主窗口生命期，主窗口关闭时一并销毁
  let devWin = null;
  let backend = null;
  let backendPort = null;
  let quitting = false;
  let backendStarted = false;
  let intentionalBackendStop = false; // 更新/冒烟演练主动停后端时，不按「意外退出」处理
  let splash = null;          // 启动闪屏窗口（点击快捷方式后立即弹出，覆盖后端启动空窗期）
  let startupRunning = false; // 防止并发触发后端启动（初始启动 / 闪屏「重试」）
  let splashPreviewTimer = null; // 预览模式的进度循环定时器
  let splashT0 = 0;           // 闪屏首帧时刻：启动日志的「距首帧毫秒」与「已用」都以它为基准
  let splashLastLogAt = 0;    // 上一条启动日志的时刻（算单步耗时）
  let splashReady = false;    // 闪屏页面是否已加载完（未加载完的日志先排队，加载后一次补发）
  let splashLogQueue = [];    // 待补发的启动日志
  let splashLastState = null; // 最后一条启动状态（页面晚加载时补一次，避免停在初始文案）
  let closeOverlayTimer = null;  // 「正在关闭」遮罩的延迟定时器（超时才显示，避免闪一下）
  let closeOverlayShown = false; // 遮罩是否已推送渲染进程（防重复注入）

  const isDev = !app.isPackaged;
  const mockMode = process.env.HOLZYN_UPDATER_MOCK === '1'; // 开发冒烟：模拟「发现新版本→下载→可安装」
  // 闪屏预览模式：HOLZYN_SPLASH_PREVIEW=1 时只展示闪屏（进度循环动画），不启动后端、不自动关闭，供设计评审
  const splashPreview = process.env.HOLZYN_SPLASH_PREVIEW === '1';
  // U4 便携版检测：electron-builder portable 目标运行时注入 PORTABLE_EXECUTABLE_DIR；
  // 便携版不支持 electron-updater 自动安装 → 引导下载（设计文档 §12）
  const isPortable = app.isPackaged && !!process.env.PORTABLE_EXECUTABLE_DIR;
  const dataRoot = process.env.LOCALAPPDATA
    ? path.join(process.env.LOCALAPPDATA, 'HolzynActor')
    : path.join(app.getPath('userData'), 'HolzynActor');
  const logDir = path.join(dataRoot, 'logs');
  fs.mkdirSync(logDir, { recursive: true });
  const consoleLog = fs.createWriteStream(path.join(logDir, 'holzyn-actor-console.log'), { flags: 'a' });
  let uiLocale = i18n.DEFAULT_LOCALE;
  const tr = (key, params) => i18n.translate(uiLocale, key, params);

  function log(line) {
    const t = new Date().toISOString();
    consoleLog.write(`[${t}] ${line}\n`);
  }

  /**
   * 版本变更时清一次渲染进程（Chromium）的 HTTP 缓存。
   *
   * <p><b>为什么非清不可</b>：1.1.3 之前后端对 index.html 与 /assets/* 都不写 Cache-Control，
   * Chromium 走「启发式缓存」，会把旧壳页和旧分片留在磁盘里按分钟级新鲜度继续复用——实测装了
   * 含新功能的包之后，客户端仍在跑上一版的 {@code index-B3Q7AWoa.js} / {@code NewProjectView-D8gl_L1A.js}，
   * 表现成「版本号更新了、界面还是旧的、新功能一次都不触发」。后端已改成壳页 no-store，
   * 但已经落盘的旧条目只能在这里清掉。</p>
   *
   * @returns {Promise<void>} 清理失败只记日志，不阻塞启动
   */
  async function purgeStaleHttpCache() {
    const marker = path.join(app.getPath('userData'), 'cache-version.json');
    let last = '';
    try {
      last = JSON.parse(fs.readFileSync(marker, 'utf8')).version || '';
    } catch (_) { /* 首次运行：没有标记文件 */ }
    const current = app.getVersion();
    if (last === current) return;
    try {
      await session.defaultSession.clearCache();
      await session.defaultSession.clearStorageData({ storages: ['serviceworkers', 'cachestorage'] });
      log(`[缓存] 版本 ${last || '（无）'} → ${current}，已清空渲染进程 HTTP 缓存`);
      splashLog(tr('splash.log.cacheUpdated'));
    } catch (e) {
      log(`[缓存] 清理失败（不影响启动）：${(e && e.message) || e}`);
    }
    try {
      fs.writeFileSync(marker, JSON.stringify({ version: current, at: new Date().toISOString() }));
    } catch (_) { /* 标记写不进去就下个版本再清一次 */ }
  }

  // ==================== 更新器状态与事件（→ 渲染进程） ====================
  const updaterState = {
    enabled: !!autoUpdater && !isPortable, // 便携版自动安装不可用（走引导下载）
    portable: isPortable,
    isDev,
    mock: mockMode,
    currentVersion: app.getVersion(),
    status: 'idle',            // idle | checking | available | downloading | downloaded | not-available | error | installing
    info: null,                // UpdateInfo（version / releaseNotes / releaseName / files…）
    progress: null,            // { percent, transferred, total, bytesPerSecond }
    error: null,
    errorKey: null,
    errorParams: null,
    autoCheck: true,
    channel: 'latest',         // latest(stable) | beta
  };
  let websitePromotedRelease = null;
  let siteReleasePageUrl = '';
  let siteReleaseInstallerUrl = '';

  function setUpdaterError(key, params = null) {
    updaterState.errorKey = key;
    updaterState.errorParams = params;
    updaterState.error = null;
  }

  function clearUpdaterError() {
    updaterState.errorKey = null;
    updaterState.errorParams = null;
    updaterState.error = null;
  }

  function updaterStateSnapshot() {
    const error = updaterState.errorKey
      ? tr(updaterState.errorKey, updaterState.errorParams)
      : updaterState.error;
    return { ...updaterState, error };
  }

  function pushUpdaterState() {
    if (win && !win.isDestroyed()) {
      win.webContents.send('holzyn:updater:state', updaterStateSnapshot());
    }
  }

  function safeHttpUrl(value) {
    if (typeof value !== 'string' || !value.trim()) return '';
    try {
      const parsed = new URL(value.trim());
      return parsed.protocol === 'http:' || parsed.protocol === 'https:' ? parsed.toString() : '';
    } catch (_) {
      return '';
    }
  }

  function rememberReleaseLinks(source) {
    if (!source || typeof source !== 'object') return;
    const page = safeHttpUrl(source.releasePageUrl);
    const installer = safeHttpUrl(source.installerUrl);
    if (page) siteReleasePageUrl = page;
    if (installer) siteReleaseInstallerUrl = installer;
  }

  function siteReleaseInfo(release) {
    rememberReleaseLinks(release);
    return {
      version: release.version,
      releaseName: release.name || release.tagName || `v${release.version}`,
      releaseNotes: release.body || '',
      releasePageUrl: siteReleasePageUrl,
      installerUrl: siteReleaseInstallerUrl,
    };
  }

  async function fetchBackendJson(pathname) {
    if (!backendPort) throw new Error('Backend is not ready');
    const res = await fetch(`http://127.0.0.1:${backendPort}${pathname}`, {
      headers: { Accept: 'application/json' },
      signal: AbortSignal.timeout(15000),
    });
    let body = null;
    try { body = await res.json(); } catch (_) { /* handled below */ }
    if (!res.ok || !body || body.code !== 200 || !body.data) {
      throw new Error((body && body.message) || `HTTP ${res.status}`);
    }
    rememberReleaseLinks(body.data.release || body.data);
    return body.data;
  }

  async function resolveSiteReleaseUrl() {
    const info = updaterState.info || {};
    const direct = safeHttpUrl(info.releasePageUrl) || safeHttpUrl(info.installerUrl);
    if (direct) return direct;
    if (siteReleasePageUrl) return siteReleasePageUrl;
    if (siteReleaseInstallerUrl) return siteReleaseInstallerUrl;
    try {
      await fetchBackendJson('/api/system/version');
      return siteReleasePageUrl || siteReleaseInstallerUrl;
    } catch (_) {
      return '';
    }
  }

  function loadUpdaterSettings() {
    try {
      const s = JSON.parse(fs.readFileSync(path.join(dataRoot, 'updater', 'settings.json'), 'utf8'));
      updaterState.autoCheck = s.autoCheck !== false;
      updaterState.channel = s.channel || 'latest';
    } catch (_) { /* 首次运行/损坏：使用默认值 */ }
  }

  function saveUpdaterSettings() {
    fs.mkdirSync(path.join(dataRoot, 'updater'), { recursive: true });
    fs.writeFileSync(
      path.join(dataRoot, 'updater', 'settings.json'),
      JSON.stringify({ autoCheck: updaterState.autoCheck, channel: updaterState.channel }, null, 2)
    );
  }

  // ==================== 桌面端行为设置（后台运行 / 系统托盘） ====================
  const desktopSettingsFile = () => path.join(dataRoot, 'desktop-settings.json');
  let closeToTray = true; // 关闭窗口 → 最小化到系统托盘（后台运行），世界继续；默认开启
  // 后端端口记忆：窗口用 http://127.0.0.1:<port> 打开，而 localStorage 按 origin（含端口）隔离——
  // 端口每次启动都变，等于每次启动都换一份空的本地状态（主题/布局/教程进度/引导标记全丢）。
  // 所以优先复用上次的端口，只有被占用时才回退随机端口。
  let preferredPort = null;

  function loadDesktopSettings() {
    uiLocale = i18n.resolveLocale(null, app.getLocale());
    try {
      const s = JSON.parse(fs.readFileSync(desktopSettingsFile(), 'utf8'));
      if (typeof s.closeToTray === 'boolean') closeToTray = s.closeToTray;
      const storedLocale = i18n.normalizeLocale(s.locale);
      if (storedLocale) uiLocale = storedLocale;
      const p = Number(s.preferredPort);
      if (Number.isInteger(p) && p > 0 && p < 65536) preferredPort = p;
    } catch (_) { /* 首次运行/损坏：使用默认值 */ }
  }

  function saveDesktopSettings() {
    try {
      fs.mkdirSync(dataRoot, { recursive: true });
      fs.writeFileSync(desktopSettingsFile(), JSON.stringify({ closeToTray, preferredPort, locale: uiLocale }, null, 2));
    } catch (_) { /* 忽略写入失败 */ }
  }

  function configureUpdater() {
    if (!autoUpdater) return;
    autoUpdater.autoDownload = true;          // 发现即下载，但不自动安装（安装时机由玩家确认）
    autoUpdater.autoInstallOnAppQuit = false; // 保证自定义「停后端→备份→安装」顺序执行
    autoUpdater.allowDowngrade = true;        // U3 双通道：beta 玩家切回 stable（降级）或回滚重装旧版时允许
    // 通道语义：'latest'=stable（latest.yml）/ 'beta'（latest-beta.yml）；默认 stable
    autoUpdater.channel = updaterState.channel === 'beta' ? 'beta' : 'latest';
    autoUpdater.logger = {
      info: (m) => log(`[updater] ${m}`),
      warn: (m) => log(`[updater] ${m}`),
      error: (m) => log(`[updater] ${m}`),
      debug: (m) => log(`[updater] ${m}`),
    };
    autoUpdater.on('checking-for-update', () => {
      updaterState.status = 'checking';
      clearUpdaterError();
      pushUpdaterState();
    });
    autoUpdater.on('update-available', (info) => {
      const promoted = websitePromotedRelease;
      websitePromotedRelease = null;
      updaterState.status = 'available';
      updaterState.info = promoted
        ? {
            ...info,
            releaseName: promoted.releaseName || info.releaseName,
            releaseNotes: promoted.releaseNotes || info.releaseNotes,
            releasePageUrl: promoted.releasePageUrl,
            installerUrl: promoted.installerUrl,
          }
        : info;
      clearUpdaterError();
      pushUpdaterState();
    });
    autoUpdater.on('update-not-available', (info) => {
      if (websitePromotedRelease) {
        updaterState.status = 'error';
        clearUpdaterError();
        updaterState.error = tr('updater.installerNotReady');
        updaterState.info = websitePromotedRelease;
        websitePromotedRelease = null;
        pushUpdaterState();
        return;
      }
      updaterState.status = 'not-available';
      updaterState.info = info;
      clearUpdaterError();
      pushUpdaterState();
    });
    autoUpdater.on('download-progress', (p) => {
      updaterState.status = 'downloading';
      updaterState.progress = p;
      clearUpdaterError();
      pushUpdaterState();
    });
    autoUpdater.on('update-downloaded', (info) => {
      updaterState.status = 'downloaded';
      updaterState.info = { ...(updaterState.info || {}), ...info };
      clearUpdaterError();
      pushUpdaterState();
    });
    autoUpdater.on('error', (err) => {
      websitePromotedRelease = null;
      updaterState.status = 'error';
      clearUpdaterError();
      updaterState.error = String((err && err.message) || err);
      log(`[updater] error: ${updaterState.error}`);
      pushUpdaterState();
    });
  }

  /** 开发冒烟模式：模拟「发现新版本 → 下载 → 就绪」，用于不发布真实版本的 UI/备份/顺序联调 */
  function mockCheckForUpdate() {
    updaterState.status = 'checking';
    clearUpdaterError();
    pushUpdaterState();
    setTimeout(() => {
      updaterState.status = 'available';
      updaterState.info = {
        version: '1.2.0-beta.1',
        releaseName: 'v1.2.0-beta.1',
        releaseNotes: tr('updater.mockNotes'),
      };
      pushUpdaterState();
      let pct = 0;
      const iv = setInterval(() => {
        pct = Math.min(100, pct + 7);
        updaterState.status = 'downloading';
        updaterState.progress = {
          percent: pct,
          transferred: Math.round((pct / 100) * 260 * 1024 * 1024),
          total: 260 * 1024 * 1024,
          bytesPerSecond: 4 * 1024 * 1024,
        };
        pushUpdaterState();
        if (pct >= 100) {
          clearInterval(iv);
          updaterState.status = 'downloaded';
          pushUpdaterState();
        }
      }, 180);
    }, 700);
  }

  // The own-site result decides availability; electron-updater still resolves the install manifest.
  async function checkForUpdate() {
    if (mockMode) { mockCheckForUpdate(); return; }
    websitePromotedRelease = null;
    updaterState.status = 'checking';
    updaterState.progress = null;
    clearUpdaterError();
    pushUpdaterState();
    try {
      const channel = updaterState.channel === 'beta' ? 'beta' : 'latest';
      const data = await fetchBackendJson(`/api/system/update?channel=${channel}`);
      if (data.status === 'unconfigured' || data.configured === false) {
        updaterState.status = 'unconfigured';
        updaterState.info = null;
        clearUpdaterError();
        pushUpdaterState();
        return;
      }
      if (data.status === 'not-available') {
        updaterState.status = 'not-available';
        updaterState.info = data.release ? siteReleaseInfo(data.release) : null;
        clearUpdaterError();
        pushUpdaterState();
        return;
      }
      if (data.status !== 'available' || !data.release) {
        throw new Error('更新源返回了无法识别的状态');
      }
      const info = siteReleaseInfo(data.release);
      if (isPortable) {
        updaterState.status = 'available';
        updaterState.info = info;
        clearUpdaterError();
        pushUpdaterState();
        return;
      }
      if (!autoUpdater) {
        updaterState.status = 'error';
        updaterState.info = info;
        setUpdaterError('updater.moduleUnavailable');
        pushUpdaterState();
        return;
      }
      if (!app.isPackaged && !fs.existsSync(path.join(__dirname, 'dev-app-update.yml'))) {
        updaterState.status = 'error';
        updaterState.info = info;
        setUpdaterError('updater.devNotConfigured');
        pushUpdaterState();
        return;
      }
      websitePromotedRelease = info;
      updaterState.status = 'available';
      updaterState.info = info;
      clearUpdaterError();
      pushUpdaterState();
      autoUpdater.checkForUpdates().catch((err) => {
        websitePromotedRelease = null;
        updaterState.status = 'error';
        clearUpdaterError();
        updaterState.error = String((err && err.message) || err);
        log(`[updater] error: ${updaterState.error}`);
        pushUpdaterState();
      });
    } catch (err) {
      websitePromotedRelease = null;
      updaterState.status = 'error';
      clearUpdaterError();
      updaterState.error = String((err && err.message) || err);
      log(`[updater] error: ${updaterState.error}`);
      pushUpdaterState();
    }
  }

  // ==================== 更新前备份 / 回滚标记（U2 数据安全） ====================

  /** 更新前自动备份 data+uploads → backups/pre-update-<newVersion>-<时间戳>；滚动保留 3 份 */
  function createPreUpdateBackup(newVersion) {
    const backupsDir = path.join(dataRoot, 'backups');
    fs.mkdirSync(backupsDir, { recursive: true });
    const stamp = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19);
    const target = path.join(backupsDir, `pre-update-${newVersion || 'unknown'}-${stamp}`);
    fs.mkdirSync(target, { recursive: true });
    const copied = [];
    for (const sub of ['data', 'uploads']) {
      const src = path.join(dataRoot, sub);
      if (fs.existsSync(src)) {
        fs.cpSync(src, path.join(target, sub), { recursive: true });
        copied.push(sub);
      }
    }
    fs.writeFileSync(
      path.join(target, 'manifest.json'),
      JSON.stringify({ appVersion: app.getVersion(), newVersion, createdAt: new Date().toISOString(), dirs: copied }, null, 2)
    );
    log(`[updater] 备份完成: ${target} (${copied.join(',')})`);

    // 滚动清理：只保留最近 BACKUP_KEEP 份
    const dirs = fs.readdirSync(backupsDir)
      .filter((n) => n.startsWith('pre-update-'))
      .map((n) => ({ n, t: fs.statSync(path.join(backupsDir, n)).mtimeMs }))
      .sort((a, b) => b.t - a.t);
    for (const d of dirs.slice(BACKUP_KEEP)) {
      try { fs.rmSync(path.join(backupsDir, d.n), { recursive: true, force: true }); } catch (_) { /* ignore */ }
    }
    return target;
  }

  function updaterDir() { return path.join(dataRoot, 'updater'); }

  function writePendingInstall(newVersion, backupDir) {
    fs.mkdirSync(updaterDir(), { recursive: true });
    const pending = { newVersion, backupDir, installedAt: new Date().toISOString(), attempts: 0 };
    fs.writeFileSync(path.join(updaterDir(), 'pending-install.json'), JSON.stringify(pending, null, 2));
    return pending;
  }

  function readPendingInstall() {
    try { return JSON.parse(fs.readFileSync(path.join(updaterDir(), 'pending-install.json'), 'utf8')); } catch (_) { return null; }
  }

  function clearPendingInstall() {
    try { fs.rmSync(path.join(updaterDir(), 'pending-install.json'), { force: true }); } catch (_) { /* ignore */ }
  }

  function recordLastGood() {
    fs.mkdirSync(updaterDir(), { recursive: true });
    fs.writeFileSync(
      path.join(updaterDir(), 'last-good-version.json'),
      JSON.stringify({ version: app.getVersion(), bootAt: new Date().toISOString() }, null, 2)
    );
  }

  /** 新版本启动失败：把最新备份的 data/uploads 拷回数据目录（当前损坏数据先移走留痕） */
  function restoreBackup(backupDir) {
    if (!backupDir || !fs.existsSync(backupDir)) return false;
    let ok = true;
    for (const sub of ['data', 'uploads']) {
      const src = path.join(backupDir, sub);
      if (!fs.existsSync(src)) continue;
      const dest = path.join(dataRoot, sub);
      const corrupt = path.join(dataRoot, `.corrupt-${sub}-${Date.now()}`);
      try {
        if (fs.existsSync(dest)) fs.renameSync(dest, corrupt);
        fs.cpSync(src, dest, { recursive: true });
        fs.rmSync(corrupt, { recursive: true, force: true });
      } catch (e) {
        log(`[updater] 恢复 ${sub} 失败: ${e}`);
        ok = false;
      }
    }
    return ok;
  }

  /**
   * U3 自动重装上一正式版（设计文档 §9.2 步骤 4）。
   * <p>新版本启动失败 → 数据已恢复 → 尝试经 electron-updater 拉取更旧的正式版（allowDowngrade 已启用）
   * 并静默重装；若更新源没有更低版本（如失败的就是当前唯一正式版），返回 false 交由调用方引导手动重装。</p>
   * @returns {Promise<boolean>} true=已触发降级重装（应用将退出安装）
   */
  async function reinstallPreviousVersion() {
    if (!autoUpdater || mockMode) return false;
    try {
      // 稳定通道兜底：切到 latest 再检查（beta 玩家失败 → stable 通常更低，可降级）
      autoUpdater.channel = 'latest';
      const result = await autoUpdater.checkForUpdates();
      const remote = result && result.updateInfo && result.updateInfo.version;
      const current = app.getVersion();
      if (!remote || !isVersionLower(remote, current)) {
        log(`[updater] 自动重装：无更低版本可装（remote=${remote}, current=${current}）`);
        return false;
      }
      log(`[updater] 自动重装：发现更低版本 ${remote}，开始下载并静默安装`);
      // 数据已在 handlePostUpdateStartupFailure 中恢复；重装后旧版启动即用已恢复数据
      if (result.downloadPromise) await result.downloadPromise;
      else await autoUpdater.downloadUpdate(); // autoDownload 被外部改过时兜底
      autoUpdater.quitAndInstall(false, true);
      return true;
    } catch (e) {
      log(`[updater] 自动重装失败: ${e}`);
      return false;
    }
  }

  /** 版本号比较：a < b（按 . 分段数值比较，忽略 beta/rc 后缀差异） */
  function isVersionLower(a, b) {
    const pa = String(a).split(/[.\-]/).map((x) => parseInt(x, 10) || 0);
    const pb = String(b).split(/[.\-]/).map((x) => parseInt(x, 10) || 0);
    for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
      const x = pa[i] || 0, y = pb[i] || 0;
      if (x !== y) return x < y;
    }
    return false;
  }

  /** 启动失败时的回滚处理：恢复备份 + 自动重装旧版（U3）→ 失败再引导手动重装 */
  async function handlePostUpdateStartupFailure(pending) {
    const restored = restoreBackup(pending.backupDir);
    const releaseUrl = (await resolveSiteReleaseUrl()) || tr('updater.releasePageUnavailable');
    pending.attempts = (pending.attempts || 0) + 1;
    fs.writeFileSync(path.join(updaterDir(), 'pending-install.json'), JSON.stringify(pending, null, 2));
    log(`[updater] 新版本启动失败，数据恢复=${restored}，attempts=${pending.attempts}`);

    // 自动重装上一正式版（数据已恢复；若更新源无更低版本则降级为手动引导）
    if (pending.attempts <= 1) {
      const reinstalling = await reinstallPreviousVersion();
      if (reinstalling) return; // 应用即将退出重装，不再弹窗
    }

    if (pending.attempts >= 2) clearPendingInstall(); // 多次失败不再自动恢复，交给玩家
    dialog.showMessageBox({
      type: 'warning',
      title: tr('updater.postInstallTitle'),
      message: tr(
        restored ? 'updater.postInstallMessageRestored' : 'updater.postInstallMessageAttempted',
        { version: pending.newVersion || '' }
      ),
      detail: tr('updater.postInstallDetail', {
        url: releaseUrl,
        backup: pending.backupDir || path.join(dataRoot, 'backups'),
      }),
      buttons: [tr('updater.openDownload'), tr('updater.openData'), tr('updater.acknowledge')],
      defaultId: 0,
      cancelId: 2,
    }).then(({ response }) => {
      if (response === 0) {
        resolveSiteReleaseUrl().then((url) => { if (url) shell.openExternal(url); });
      }
      else if (response === 1) shell.openPath(dataRoot);
    });
  }

  // ==================== 启动闪屏（IDEA 式等待弹窗） ====================

  /** 立即弹出启动闪屏：无边框、屏幕居中、不占任务栏（普通层级，可被其他窗口遮挡）；浅色纯色画布 + 10px 方格 */
  function createSplash() {
    if (splash && !splash.isDestroyed()) return;
    splashT0 = Date.now();
    splashLastLogAt = 0;
    splashReady = false;
    splashLogQueue = [];
    splashLastState = null;
    splash = new BrowserWindow({
      width: SPLASH_WIDTH,
      height: SPLASH_HEIGHT,
      useContentSize: true,  // 内容区精确等于设定尺寸（640×400，与 IDEA splash.png 一致）
      frame: false,
      thickFrame: false,     // 去掉 Windows 隐形缩放边框，避免内宽多出 2px
      resizable: false,
      maximizable: false,
      fullscreenable: false,
      center: true,
      show: false,
      skipTaskbar: true,
      // 与页面画布同色：首帧绘制前也不会闪一下深色
      backgroundColor: '#E8EBF1',
      title: tr('window.splashTitle'),
      webPreferences: {
        preload: path.join(__dirname, SPLASH_PRELOAD),
        contextIsolation: true,
        nodeIntegration: false,
        sandbox: true,
      },
    });
    splash.setMenuBarVisibility(false);
    splash.setContentSize(SPLASH_WIDTH, SPLASH_HEIGHT); // 强制内容区精确等于 IDEA splash.png 尺寸（640×400）
    splash.loadFile(path.join(__dirname, SPLASH_HTML), { query: { lang: uiLocale } });
    // 页面加载完才能收到 IPC：之前产生的日志与状态在这里一次补发，否则前 1 秒的进度是空的
    splash.webContents.once('did-finish-load', () => {
      if (!splash || splash.isDestroyed()) return;
      splashReady = true;
      for (const entry of splashLogQueue.splice(0)) {
        splash.webContents.send('holzyn:splash:log', entry);
      }
      if (splashLastState) splash.webContents.send('holzyn:splash:state', splashLastState);
    });
    splash.once('ready-to-show', () => {
      splash.show();
      splash.focus();
    });
    splash.on('closed', () => {
      splash = null;
      splashReady = false;
      splashLogQueue = [];
      splashLastState = null;
      if (splashPreviewTimer) {
        clearTimeout(splashPreviewTimer);
        clearInterval(splashPreviewTimer);
        splashPreviewTimer = null;
      }
      if (splashPreview) app.quit(); // 预览模式：关掉闪屏即退出应用
    });
  }

  /**
   * 推一条启动日志给闪屏。
   *
   * <p><b>只写真实发生的事</b>：每个调用点都落在启动链路的实际位置（拿到端口后、进程拉起后、
   * 健康检查通过后…），不编造步骤——日志唯一的价值是「卡在哪一步」，编出来的日志在真卡住时
   * 只会误导。文案只用人能读的话（不带端口号与轮询次数），单步耗时由相邻两条日志的间隔算出。</p>
   *
   * <p>页面还没加载完时先入队，`did-finish-load` 后一次补发：否则刚弹出闪屏的那一秒是空的。</p>
   *
   * @param {string} text 日志正文（一行一件事）
   */
  function splashLog(text) {
    if (!text) return;
    if (!splashT0) splashT0 = Date.now();
    const at = Date.now() - splashT0;
    const entry = { text, at, dur: splashLastLogAt ? at - splashLastLogAt : at };
    splashLastLogAt = at;
    log(`[splash] +${at}ms (${entry.dur}ms) ${text}`);
    if (splashReady && splash && !splash.isDestroyed()) {
      splash.webContents.send('holzyn:splash:log', entry);
    } else {
      splashLogQueue.push(entry);
    }
  }

  /**
   * 预览模式的剧本：按真实启动顺序演一遍（阶段 + 进度 + 日志）。
   *
   * <p>仅用于设计评审（`HOLZYN_SPLASH_PREVIEW=1`）：不启动后端、不关闭窗口、到 100% 后重置重播。
   * 文案与真实链路一致，评审时看到的版面与真机启动时相同。</p>
   */
  const SPLASH_PREVIEW_SCRIPT = [
    { phase: 'prepare', logKey: 'splash.log.windowReady', pct: 6, gap: 520 },
    { phase: 'prepare', logKey: 'splash.log.envPassed', pct: 13, gap: 400 },
    { phase: 'boot', logKey: 'splash.log.portReady', pct: 19, gap: 320 },
    { phase: 'boot', logKey: 'splash.log.backendStarted', pct: 27, gap: 820 },
    { phase: 'data', logKey: 'splash.log.db', pct: 41, gap: 1100 },
    { phase: 'data', logKey: 'splash.log.ai', pct: 57, gap: 1300 },
    { phase: 'data', logKey: 'splash.log.clock', pct: 72, gap: 1000 },
    { phase: 'data', logKey: 'splash.log.engine', pct: 84, gap: 900 },
    { phase: 'data', logKey: 'splash.log.backendReady', pct: 92, gap: 700 },
    { phase: 'ui', logKey: 'splash.log.loadingUi', pct: 97, gap: 620 },
    { phase: 'ui', logKey: 'splash.log.uiReady', pct: 100, gap: 2400 },
  ];

  /** 闪屏预览模式：循环播放剧本，供设计评审与截图 */
  function runSplashPreview() {
    let idx = 0;
    const step = () => {
      if (!splash || splash.isDestroyed()) return;
      if (idx >= SPLASH_PREVIEW_SCRIPT.length) {
        idx = 0;
        sendSplashState({ state: 'loading', progress: 0, label: tr(SPLASH_PHASE.prepare), reset: true, elapsed: 0 });
        splashPreviewTimer = setTimeout(step, 900);
        return;
      }
      const item = SPLASH_PREVIEW_SCRIPT[idx++];
      splashLog(tr(item.logKey));
      sendSplashState({
        state: 'loading',
        progress: item.pct,
        label: tr(SPLASH_PHASE[item.phase]),
        elapsed: Date.now() - splashT0,
      });
      splashPreviewTimer = setTimeout(step, item.gap);
    };
    splashPreviewTimer = setTimeout(step, 420);
  }

  /** 推启动状态给闪屏页面（loading 阶段/进度 / done 完成 / error 错误） */
  function sendSplashState(state) {
    if (!state) return;
    splashLastState = state;
    if (splash && !splash.isDestroyed()) {
      splash.webContents.send('holzyn:splash:state', state);
    }
  }

  /**
   * 把一次阶段推进包成闪屏状态。
   *
   * <p>「已用时间」统一在这里算，进度推送与日志推送才不会各说一套：日志那一侧由
   * `splashLog` 按同一起点累加，两条通道看到的秒数一致。</p>
   *
   * @param {{progress:number,label:string}} s 阶段推进
   * @returns {{state:string,progress:number,label:string,elapsed:number}} 闪屏状态
   */
  function stageState(s) {
    return {
      state: 'loading',
      progress: s.progress,
      label: s.label,
      elapsed: splashT0 ? Date.now() - splashT0 : 0,
    };
  }

  /** 销毁闪屏（主窗口就绪淡出后调用） */
  function closeSplash() {
    if (splash && !splash.isDestroyed()) splash.destroy();
    splash = null;
  }

  /**
   * 退出过渡层：延迟 {@link CLOSE_OVERLAY_DELAY_MS} 后才推送「正在关闭」遮罩。
   * <p>为什么要延迟：JVM 退出根因修复后，正常关闭约 0.4s，立刻弹遮罩会变成「闪一下」的假卡顿；
   * 只有真正在等（后端收尾、强杀兜底、更新前备份）时才让用户看到反馈。</p>
   *
   * @param {string} label 遮罩文案
   * @returns {() => void} 取消函数（关闭在延迟窗口内完成时调用，则什么都不显示）
   */
  function scheduleClosingOverlay(label) {
    if (closeOverlayTimer || closeOverlayShown) return () => {};
    closeOverlayTimer = setTimeout(() => {
      closeOverlayTimer = null;
      showClosingOverlay(label);
    }, CLOSE_OVERLAY_DELAY_MS);
    return () => {
      if (closeOverlayTimer) {
        clearTimeout(closeOverlayTimer);
        closeOverlayTimer = null;
      }
    };
  }

  /** 立即让主窗口浮出「正在关闭」遮罩（主窗口不可见时退回启动闪屏状态区，避免无反馈） */
  function showClosingOverlay(label) {
    if (closeOverlayShown) return;
    closeOverlayShown = true;
    if (win && !win.isDestroyed() && !win.webContents.isDestroyed() && win.isVisible()) {
      try {
        win.webContents.send('holzyn:app:closing', { label, hint: tr('closing.hint') });
        log(`[quit] 显示关闭过渡层：${label}`);
        return;
      } catch (_) { /* 渲染进程不可用：退回闪屏/静默退出 */ }
    }
    if (splash && !splash.isDestroyed()) {
      // 启动失败时主窗口可能从未创建，只剩闪屏：复用闪屏自己的状态区给反馈
      sendSplashState({ state: 'loading', progress: 100, label });
    }
  }

  /** 收起关闭过渡层（更新流程中止、开发态重启后端等「其实不用退出」的场景） */
  function hideClosingOverlay() {
    if (closeOverlayTimer) { clearTimeout(closeOverlayTimer); closeOverlayTimer = null; }
    if (!closeOverlayShown) return;
    closeOverlayShown = false;
    if (win && !win.isDestroyed() && !win.webContents.isDestroyed()) {
      try { win.webContents.send('holzyn:app:closing-cancel'); } catch (_) { /* ignore */ }
    }
  }

  /** 后端就绪 + 主窗口可见后：闪屏进度拉满并淡出关闭 */
  function finishSplash() {
    splashLog(tr('splash.log.uiReady'));
    sendSplashState({
      state: 'done',
      progress: 100,
      label: tr(SPLASH_PHASE.done),
      elapsed: splashT0 ? Date.now() - splashT0 : 0,
      closing: true,
    });
    setTimeout(() => closeSplash(), SPLASH_CLOSE_DELAY_MS);
  }

  /** 闪屏「重试」：清掉残留进程后重新拉起后端，进度与日志从 0 重新开始 */
  async function retryStartup() {
    if (startupRunning) return;
    startupRunning = true;
    splashT0 = Date.now();
    splashLastLogAt = 0;
    sendSplashState({ state: 'loading', progress: 0, label: tr(SPLASH_PHASE.prepare), reset: true, elapsed: 0 });
    splashLog(tr('splash.log.backendRestarting'));
    if (backend) killBackendTree(); // 兜底：上次启动残留的进程先清掉
    backendStarted = false;
    const onStage = (s) => sendSplashState(stageState(s));
    const result = await startBackend({ onStage, onError: (e) => sendSplashState({ state: 'error', ...e }) });
    startupRunning = false;
    if (result.ok) {
      if (!win || win.isDestroyed()) createWindow(`http://127.0.0.1:${result.port}`);
      createTray();
      scheduleStartupCheck();
    }
  }

  // ==================== 后端 sidecar 生命周期 ====================

  /**
   * 开发模式下解析后端 fat jar：取 backend/actor-app/target 里最新的 holzyn-actor-*.jar。
   *
 * <p>重构：唯一打包点从 backend/target 迁到 backend/actor-app/target（设计文档 §4.7）。</p>
   *
   * @returns {string} jar 绝对路径（找不到时回退到旧版固定名，交给后面「未找到后端 jar」的提示兜底）
   */
  function resolveLatestDevJar() {
    const targetDir = path.resolve(__dirname, '..', 'backend', 'actor-app', 'target');
    try {
      const jars = fs.readdirSync(targetDir)
        .filter((f) => /^holzyn-actor-.*\.jar$/.test(f))
        .map((f) => ({ file: path.join(targetDir, f), mtime: fs.statSync(path.join(targetDir, f)).mtimeMs }))
        .sort((a, b) => b.mtime - a.mtime);
      if (jars.length > 0) return jars[0].file;
    } catch (_) {
      // target 不存在（还没构建过）：走下面的回退路径，由启动检查给出明确提示
    }
    return path.join(targetDir, 'holzyn-actor.jar');
  }

  function resolveBackend() {
    if (isDev) {
      // 开发模式：直接用仓库构建产物 + 本机 JDK（免打包快速联调）
      //
      // 为什么按 mtime 取最新 jar 而不是写死版本号：这里曾经硬编码 holzyn-actor-1.1.2-beta.1.jar，
      // 版本升到 1.1.3-beta.1 后 dev 模式直接「未找到后端 jar」，坑的是联调而不是发布。
      // 打包模式（extraResources）仍由 desktop/package.json 的 from 路径决定，与这里无关。
      const jar = resolveLatestDevJar();
      const java = process.env.JAVA_HOME
        ? path.join(process.env.JAVA_HOME, 'bin', 'java.exe')
        : 'java';
      return { jar, java };
    }
    return {
      jar: path.join(process.resourcesPath, 'backend', JAR_FILE),
      java: path.join(process.resourcesPath, 'runtime', 'bin', 'java.exe'),
    };
  }

  /**
   * 探测单个端口是否可监听；可用返回端口号，被占用/失败返回 null。
   *
   * @param {number} port 0 表示由系统分配空闲端口
   * @returns {Promise<number|null>}
   */
  function probePort(port) {
    return new Promise((resolve) => {
      const srv = net.createServer();
      srv.unref();
      srv.once('error', () => resolve(null));
      srv.listen(port, '127.0.0.1', () => {
        const p = srv.address().port;
        srv.close(() => resolve(p));
      });
    });
  }

  /**
   * 取后端端口：优先复用上次端口（保证窗口 origin 稳定 → localStorage 连续），
   * 被占用时才回退系统随机端口。
   *
 * <p> 修复：旧实现每次启动都用 `listen(0)` 随机端口，导致窗口 origin 每次都变；
   * Chromium 的 localStorage 按 origin（scheme+host+port）隔离，于是「已跳过/看完的新手引导」
   * 「主题与布局偏好」「教程进度」在每次重启后全部归零，表现为引导反复出现。</p>
   */
  async function getFreePort() {
    if (preferredPort) {
      const p = await probePort(preferredPort);
      if (p) return p;
      log(`[window] 上次端口 ${preferredPort} 被占用，回退随机端口（本次本地偏好可能与上次不连续）`);
    }
    return (await probePort(0)) || 0;
  }

  async function waitForHttp(url, timeoutMs) {
    const start = Date.now();
    while (Date.now() - start < timeoutMs) {
      try {
        const res = await fetch(url, { signal: AbortSignal.timeout(2000) });
        if (res.ok || res.status < 500) return true;
      } catch (_) { /* 未就绪，重试 */ }
      await new Promise((r) => setTimeout(r, 500));
    }
    return false;
  }

  function waitForProcExit(proc, ms) {
    return new Promise((resolve) => {
      if (!proc || proc.exitCode !== null) return resolve(true);
      const t = setTimeout(() => resolve(false), ms);
      proc.once('exit', () => { clearTimeout(t); resolve(true); });
    });
  }

  function killBackendTree() {
    if (!backend) return;
    try {
      if (process.platform === 'win32') {
        spawn('taskkill', ['/pid', String(backend.pid), '/t', '/f'], { windowsHide: true });
      } else {
        backend.kill('SIGTERM');
      }
    } catch (_) { /* ignore */ }
    backend = null;
  }

  /**
   * 优雅停后端：先请求 /api/system/shutdown（H2 干净落盘），超时再强杀进程树。
   * <p>关键：无论优雅退出还是强杀，都<b>等待进程真正退出</b>后才返回——
 * 否则 H2 文件锁未释放，紧随其后的更新前备份会 EBUSY（本机冒烟 实测踩坑：
   * 页面 SSE 长连接让 Tomcat graceful shutdown 挂起 >8s → 强杀后立刻复制 → 锁冲突）。</p>
   */
  async function stopBackendGracefully() {
    if (!backend) return;
    if (backendPort) {
      try {
        await fetch(`http://127.0.0.1:${backendPort}/api/system/shutdown`, {
          method: 'POST',
          signal: AbortSignal.timeout(5000),
        }).catch(() => { /* 端点可能未就绪，走进程级兜底 */ });
      } catch (_) { /* ignore */ }
    }
    let exited = await waitForProcExit(backend, 8000);
    if (!exited) {
      log('[backend] 优雅退出超时，强杀进程树');
      const proc = backend;
      killBackendTree();
      // 等待被强杀的进程树真正退出（taskkill /t /f 是异步的），释放 H2 文件锁后再备份
      exited = await waitForProcExit(proc, 8000);
      if (!exited) log('[backend] 警告：强杀后进程仍未退出（文件锁可能残留）');
    } else {
      backend = null;
    }
  }

  /** 启动进度追踪：后端控制台日志命中阶段标记 → 推进「真实进度」并补一条启动日志；无标记时按时间兜底平滑前进 */
  function createBootStageTracker(onStage) {
    const matched = new Set();
    const matchedAt = new Map();
    const bootStart = Date.now();
    let lastPct = 5;

    /** 没命中任何阶段标记时，按已爬到的百分比给出所属阶段 */
    const phaseByTime = (pct) => {
      if (pct >= 84) return SPLASH_PHASE.ui;
      if (pct >= 18) return SPLASH_PHASE.data;
      return SPLASH_PHASE.boot;
    };

    const current = () => {
      const elapsed = Date.now() - bootStart;
      // 时间兜底：线性爬到 85（真实就绪由 /api/health 收尾）
      const timePct = Math.min(88, 5 + (elapsed / BOOT_TIMEOUT_MS) * 80);
      let pct = Math.max(lastPct, timePct);
      const highest = [...BOOT_STAGES].reverse().find((s) => matched.has(s.key));
      if (highest) {
        // 命中阶段后在区间内缓慢爬升（15s 内走完区间），观感接近真实加载
        const since = Date.now() - (matchedAt.get(highest.key) || bootStart);
        const ramp = highest.span[0] + Math.min(1, since / 15000) * (highest.span[1] - highest.span[0]);
        pct = Math.max(pct, ramp);
      }
      pct = Math.max(0, Math.min(88, Math.round(pct)));
      const phase = highest ? SPLASH_PHASE[highest.phase] : phaseByTime(pct);
      return { pct, phase };
    };

    const emit = () => {
      const { pct, phase } = current();
      onStage({ progress: pct, label: tr(phase), elapsed: splashT0 ? Date.now() - splashT0 : 0 });
    };

    return {
      applyLine(line) {
        let changed = false;
        for (const s of BOOT_STAGES) {
          if (!matched.has(s.key) && s.re.test(line)) {
            matched.add(s.key);
            matchedAt.set(s.key, Date.now());
            lastPct = Math.max(lastPct, s.span[0]);
            changed = true;
            // 命中即记一条：日志说的就是「后端刚刚走到了哪一步」
            splashLog(tr(s.logKey));
          }
        }
        if (changed) emit();
      },
      emit,
    };
  }

  async function startBackend({ onStage = null, onError = null } = {}) {
    splashLog(tr('splash.log.checkEnv'));
    const { jar, java } = resolveBackend();
    if (!fs.existsSync(jar)) {
      const err = {
        title: tr('error.backendNotFoundTitle'),
        detail: tr('error.backendNotFoundDetail', { path: jar }),
      };
      if (onError) { onError(err); } else { dialog.showErrorBox(APP_NAME, err.detail); app.quit(); }
      return { ok: false };
    }
    if (!fs.existsSync(java)) {
      const err = {
        title: tr('error.javaNotFoundTitle'),
        detail: tr('error.javaNotFoundDetail', { path: java }),
      };
      if (onError) { onError(err); } else { dialog.showErrorBox(APP_NAME, err.detail); app.quit(); }
      return { ok: false };
    }

    splashLog(tr('splash.log.envPassed'));
    const port = await getFreePort();
    backendPort = port;
    // 记住本次端口：下次启动继续复用，保证窗口 origin（进而 localStorage）稳定
    if (port && port !== preferredPort) {
      preferredPort = port;
      saveDesktopSettings();
    }
    splashLog(tr('splash.log.portReady'));
    const env = {
      ...process.env,
      HOLOZYN_ACTOR_DATA_DIR: path.join(dataRoot, 'data'),
      HOLOZYN_ACTOR_UPLOAD_DIR: path.join(dataRoot, 'uploads'),
      HOLOZYN_ACTOR_LOG_FILE: path.join(logDir, 'holzyn-actor.log'),
      // 桌面端恒用本地 H2；调试用 H2 TCP 端口留白，避免与开发者本机实例冲突
      HOLOZYN_ACTOR_H2_TCP_ENABLED: 'false',
      SERVER_PORT: String(port),
    };
    delete env.HOLOZYN_ACTOR_DB_URL; // 屏蔽外部数据源覆盖，桌面端始终本地

    // 闪屏进度：日志阶段标记 + 时间兜底（无 onStage 时不创建，保持原有行为）
    const tracker = onStage ? createBootStageTracker(onStage) : null;
    const nudge = onStage ? setInterval(() => tracker.emit(), 800) : null;
    let failed = false;
    const fail = (err) => {
      if (failed) return;
      failed = true;
      if (nudge) clearInterval(nudge);
      if (onError) { onError({ title: err.title || tr('error.startFailed'), detail: err.detail || String((err && err.message) || err) }); }
      else if (splash && !splash.isDestroyed()) { sendSplashState({ state: 'error', title: err.title || tr('error.startFailed'), detail: err.detail || String((err && err.message) || err) }); }
      else { dialog.showErrorBox(APP_NAME, err.detail || String((err && err.message) || err)); app.quit(); }
    };

    backend = spawn(java, ['-jar', jar], { env, windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] });
    splashLog(tr('splash.log.backendStarted'));
    const feedConsole = (d) => {
      const text = d.toString();
      log(`[out] ${text}`);
      if (tracker) for (const line of text.split(/\r?\n/)) tracker.applyLine(line);
    };
    backend.stdout.on('data', feedConsole);
    backend.stderr.on('data', feedConsole);
    backend.on('error', (err) => {
      log(`[spawn-error] ${err}`);
      if (!quitting) fail({
        title: tr('error.backendSpawnTitle'),
        detail: tr('error.backendSpawnDetail', { message: err.message }),
      });
    });
    backend.on('exit', (code) => {
      log(`[exit] backend exited code=${code}`);
      backend = null;
      if (backendStarted) {
        // 就绪后的意外退出：维持原有弹错并退出
        if (!quitting && !intentionalBackendStop) {
          dialog.showErrorBox(
            APP_NAME,
            tr('error.backendCrashedDetail', {
              code,
              log: path.join(logDir, 'holzyn-actor-console.log'),
            })
          );
          app.quit();
        }
      } else if (!quitting && !intentionalBackendStop) {
        // 就绪前退出：闪屏内展示错误（可重试/退出）
        fail({
          title: tr('error.backendExitEarlyTitle'),
          detail: tr('error.backendExitEarlyDetail', {
            code,
            log: path.join(logDir, 'holzyn-actor-console.log'),
          }),
        });
      }
    });

    const ok = await waitForHttp(`http://127.0.0.1:${port}`, BOOT_TIMEOUT_MS);
    if (nudge) clearInterval(nudge);
    if (!ok) {
      if (!quitting) {
        // U2+U3 回滚：更新后首次启动失败 → 恢复备份数据 + 自动重装旧版（成功则退出装旧版；否则引导手动重装）
        const pending = readPendingInstall();
        if (pending) {
          await handlePostUpdateStartupFailure(pending);
          // 自动重装已触发时 quitAndInstall 会接管退出；未触发（引导手动）则正常退出本进程
          app.quit();
          return { ok: false };
        }
        fail({
          title: tr('error.backendTimeoutTitle'),
          detail: tr('error.backendTimeoutDetail', {
            seconds: BOOT_TIMEOUT_MS / 1000,
            log: path.join(logDir, 'holzyn-actor-console.log'),
          }),
        });
      }
      return { ok: false };
    }
    backendStarted = true;
    // 更新后首次成功启动 → 清除待安装标记（更新成功）
    if (readPendingInstall()) {
      clearPendingInstall();
      log('[updater] 新版本启动成功，更新完成');
    }
    recordLastGood();
    log(`[ready] backend ready at 127.0.0.1:${port}`);
    splashLog(tr('splash.log.backendReady'));
    if (onStage) {
      onStage({ progress: 94, label: tr(SPLASH_PHASE.ui), elapsed: splashT0 ? Date.now() - splashT0 : 0 });
    }
    return { ok: true, port };
  }

  // ==================== 窗口 ====================

  /**
   * 把「当前是否最大化」推给渲染进程（自绘标题栏据此切换「最大化/还原」图标）。
   *
   * @param {object} [target=win] 目标窗口：主窗口与开发者窗口都带自绘三键，状态各推各的
   */
  function pushWindowState(target = win) {
    if (!target || target.isDestroyed()) return;
    try {
      target.webContents.send('holzyn:window:maximized', target.isMaximized());
    } catch (_) { /* 窗口正在销毁：忽略 */ }
  }

  /**
   * 16:9 拖拽夹紧：用户手动拖边框时先反算另一边，再 setBounds 落地。
   *
   * <p>为什么不用 `win.setAspectRatio()`：Windows 上不可靠（Electron 文档中 `extraSize`
   * 标注为 macOS 专属），实测拖拽仍会破比例。`will-resize` 在 macOS/Windows 都会触发，
   * 且只由**用户手动拖拽**触发（程序化 setBounds 不触发，不会自我递归）。
   * 最大化/全屏时放行——铺满工作区是系统级预期，16:9 保证的是「窗口化状态与每次打开时」。</p>
   *
   * <p>主窗口与开发者窗口共用本函数：两个窗口的几何契约必须同源（`window-geometry.js`），
   * 否则「开发者页 16:9、主窗口 16:9」只是两处各写一遍的数字，迟早走偏。</p>
   *
   * @param {object} target 要挂守卫的窗口（主窗口 / 开发者窗口）
   */
  function applyAspectGuard(target) {
    if (!target || target.isDestroyed()) return;
    target.on('will-resize', (event, newBounds, details) => {
      if (target.isMaximized() || target.isFullScreen()) return;
      const current = target.getBounds();
      const fitted = windowGeometry.constrainToAspect(newBounds, details && details.edge, current);
      const unchanged = fitted.x === newBounds.x && fitted.y === newBounds.y
        && fitted.width === newBounds.width && fitted.height === newBounds.height;
      if (unchanged) return;
      event.preventDefault();
      target.setBounds(fitted);
    });
  }

  /**
   * 从最大化/托盘恢复后自检比例：系统还原的是「最大化之前的 bounds」，
   * 正常路径一定还是 16:9；但外部缩放工具/多屏切换可能把尺寸改飘，这里兜一层修正。
   *
   * @param {object} [target=win] 目标窗口
   * @param {string} [tag='window'] 日志前缀（区分主窗口 / dev）
   */
  function ensureAspectAfterRestore(target = win, tag = 'window') {
    if (!target || target.isDestroyed()) return;
    if (target.isMaximized() || target.isFullScreen() || target.isMinimized()) return;
    const bounds = target.getBounds();
    if (windowGeometry.isAspectRatioOk(bounds)) return;
    const fixed = windowGeometry.normalizeToAspect(bounds);
    log(`[${tag}] 恢复后尺寸 ${bounds.width}x${bounds.height} 非 16:9 → 修正为 ${fixed.width}x${fixed.height}`);
    target.setBounds(fixed);
  }

  function createWindow(url) {
    splashLog(tr('splash.log.loadingUi'));
    // 每次打开都按 16:9 基准 1280×720 开（屏幕装不下时等比缩小，最小 960×540）
    const size = windowGeometry.fitToWorkArea(screen.getPrimaryDisplay().workAreaSize);
    log(`[window] 打开主窗口 ${size.width}x${size.height}（基准 ${WINDOW_BASE_WIDTH}x${WINDOW_BASE_HEIGHT}，比例 ${WINDOW_ASPECT_RATIO.toFixed(3)} = 16:9，无边框）`);
    win = new BrowserWindow({
      width: size.width,
      height: size.height,
      minWidth: WINDOW_MIN_WIDTH,
      minHeight: WINDOW_MIN_HEIGHT,
      show: false,
      // 无边框 + 沉浸式：标题栏/边框交给我们自己的顶栏（拖拽区 + 自绘三键）
      frame: false,
      thickFrame: true, // 保留 Windows 阴影与缩放热区（贴边分屏、拖拽缩放仍可用）
      titleBarStyle: 'hidden',
      autoHideMenuBar: true,
      backgroundColor: '#0B1220',
      title: tr('window.mainTitle'),
      icon: path.join(__dirname, 'build', 'icon.png'),
      webPreferences: {
        preload: path.join(__dirname, 'preload.js'),
        contextIsolation: true,
        nodeIntegration: false,
        sandbox: true,
      },
    });
    win.setMenuBarVisibility(false);
    win.center();
    applyAspectGuard(win);
    win.on('maximize', () => pushWindowState(win));
    win.on('unmaximize', () => { ensureAspectAfterRestore(win); pushWindowState(win); });
    win.on('restore', () => { ensureAspectAfterRestore(win); pushWindowState(win); });
    win.webContents.on('did-finish-load', () => pushWindowState(win));
    win.once('ready-to-show', () => {
      win.show();
      win.focus();
      maybeShowSecurityNotice(); // U4：无签名首次运行展示安全说明（标记位防重复）
      finishSplash(); // 主窗口已可见 → 闪屏进度拉满并淡出关闭
    });
    // 应用内新窗口/外部链接一律交系统默认浏览器，避免弹出空壳窗口
    win.webContents.setWindowOpenHandler(({ url: target }) => {
      if (/^https?:\/\//.test(target)) shell.openExternal(target);
      return { action: 'deny' };
    });
    win.loadURL(url);
    // 关闭窗口：默认最小化到系统托盘（后台运行），世界继续推进；真正退出由托盘菜单/设置决定
    win.on('close', (e) => {
      if (quitting) return;
      if (closeToTray) {
        e.preventDefault();
        hideToTray();
        return;
      }
      // 「关闭窗口=退出」模式：以前直接关窗 → window-all-closed → app.quit() → before-quit 的
      // killBackendTree() 直接强杀后端，H2 不是干净落盘。现在拦住关闭，走统一的
      // 「优雅停后端 → 关窗退出」时序（与托盘退出完全一致，同样有延迟遮罩兜底）。
      e.preventDefault();
      quitApp();
    });
    win.on('closed', () => {
      win = null;
      // 主窗口消失 → 开发者窗口一并销毁（否则会留下一个「后端已停、数据全空」的独立窗口）
      closeDevWindow();
    });
  }

  // ==================== 开发者控制台独立窗口 ====================

  /**
   * 打开（或聚焦）开发者控制台窗口。
   *
   * <p>设计取舍：</p>
   * <ul>
   *   <li><b>单例</b>：重复点击只聚焦已有窗口，不做多开——多开会让「同一个参数两处编辑、
   *       各自显示旧值」成为常态。</li>
   *   <li><b>非模态</b>：不设 parent。开发者需要一边看世界一边改参数，模态会把主窗口锁死。</li>
   *   <li><b>同 origin</b>（127.0.0.1:同一端口）：与主窗口共享 localStorage/IndexedDB，
   *       因此「5 连击解锁」只需做一次，两个窗口都认得。</li>
   *   <li><b>与主窗口同一套几何</b>：16:9 + 基准逻辑尺寸 1280×720（UI 设计画布）。开发者页与主应用
   *       共用同一套断点/密度/限宽档位，窗口比例一旦放飞，「开发者页里调好的版式回主窗口就挤出滚动条」；
   *       基准也只允许有一个来源（`window-geometry.js`），才能直接按 1280×720 截图验收两个窗口。</li>
   *   <li><b>跟随主窗口关闭</b>：主窗口关闭/退出时一并销毁，避免残留一个「后端已停但窗口还在」的空壳。</li>
   * </ul>
   *
   * @param {string} [route='/dev/overview'] 目标路由（同 origin 内的相对路径）
   * @returns {object|null} 窗口是否可用（{ ok: true } / { ok:false, reason }）
   */
  function createDevWindow(route = '/dev/overview') {
    if (!backendPort) return { ok: false, reason: tr('dev.backendNotReady') };
    const url = `http://127.0.0.1:${backendPort}${route.startsWith('/') ? route : '/' + route}`;
    if (devWin && !devWin.isDestroyed()) {
      if (!devWin.isVisible()) devWin.show();
      devWin.focus();
      devWin.loadURL(url);
      return { ok: true };
    }
    const work = screen.getPrimaryDisplay().workAreaSize;
    // 与主窗口同源：基准 1280×720（16:9），屏幕装不下等比缩小，最小 960×540
    const size = windowGeometry.fitToWorkArea(work);
    log(`[dev] 打开开发者控制台窗口 ${size.width}x${size.height}（基准 ${WINDOW_BASE_WIDTH}x${WINDOW_BASE_HEIGHT}，比例 ${WINDOW_ASPECT_RATIO.toFixed(3)} = 16:9）→ ${url}`);
    devWin = new BrowserWindow({
      width: size.width,
      height: size.height,
      minWidth: WINDOW_MIN_WIDTH,
      minHeight: WINDOW_MIN_HEIGHT,
      show: false,
      frame: false,
      thickFrame: true,
      titleBarStyle: 'hidden',
      autoHideMenuBar: true,
      backgroundColor: '#0B1220',
      title: tr('window.devTitle'),
      icon: path.join(__dirname, 'build', 'icon.png'),
      webPreferences: {
        preload: path.join(__dirname, 'preload.js'),
        contextIsolation: true,
        nodeIntegration: false,
        sandbox: true,
      },
    });
    devWin.setMenuBarVisibility(false);
    devWin.center();
    // 与主窗口同一套 16:9 守卫：拖边框反算另一边；最大化/全屏放行（铺满工作区是系统级预期）。
    // 自绘三键的状态也各推各的，否则开发者窗口最大化后图标仍停在「最大化」态。
    applyAspectGuard(devWin);
    devWin.on('maximize', () => pushWindowState(devWin));
    devWin.on('unmaximize', () => { ensureAspectAfterRestore(devWin, 'dev'); pushWindowState(devWin); });
    devWin.on('restore', () => { ensureAspectAfterRestore(devWin, 'dev'); pushWindowState(devWin); });
    devWin.webContents.on('did-finish-load', () => pushWindowState(devWin));
    devWin.once('ready-to-show', () => { devWin.show(); devWin.focus(); pushWindowState(devWin); });
    devWin.on('closed', () => { devWin = null; });
    devWin.webContents.setWindowOpenHandler(({ url: target }) => {
      if (/^https?:\/\//.test(target)) shell.openExternal(target);
      return { action: 'deny' };
    });
    // 路由一旦离开 /dev，就说明用户点了「返回」或从开发者页跳去了别的界面。
    // 此时必须关掉这个独立窗口：主窗口本来就已经显示着那个界面（通常是当前世界），
    // 让开发者窗口也跳过去，用户看到的就是两个一模一样的世界界面。
    devWin.webContents.on('did-navigate-in-page', (_e, target) => {
      if (!devWin || devWin.isDestroyed()) return;
      let pathname = '';
      try { pathname = new URL(target).pathname; } catch (_) { return; }
      if (pathname.startsWith('/dev')) return;
      log(`[dev] 开发者窗口离开 /dev（${pathname}）→ 关闭独立窗口并聚焦主窗口`);
      closeDevWindow();
      if (win && !win.isDestroyed()) { win.show(); win.focus(); }
    });
    devWin.loadURL(url);
    return { ok: true };
  }

  /**
   * 关闭开发者控制台窗口（主窗口关闭/退出时调用）。
   */
  function closeDevWindow() {
    if (devWin && !devWin.isDestroyed()) devWin.destroy();
    devWin = null;
  }

  /**
   * 保存并重启后端（开发者页「需重启参数」的落地动作）。
   *
   * <p>时序：优雅停（/api/system/shutdown → 等进程真退出，释放 H2 锁）→ 重新拉起 →
   * 两个窗口 loadURL 到新端口。之所以不用 app.relaunch()：那会把主窗口、托盘、
   * 闪屏全部重来一遍，用户视角是「整个应用闪了一下」，而这里只需要换后端。</p>
   *
   * @returns {Promise<{ok:boolean, port?:number, reason?:string}>} 结果
   */
  async function restartBackendForDev() {
    if (startupRunning) return { ok: false, reason: tr('dev.backendStarting') };
    if (!backend) return { ok: false, reason: tr('dev.backendMissing') };
    log('[dev] 收到「保存并重启后端」请求');
    intentionalBackendStop = true;
    try {
      await stopBackendGracefully();
      backendStarted = false;
      const result = await startBackend();
      if (!result.ok) {
        intentionalBackendStop = false;
        log('[dev] 重启后端失败');
        return { ok: false, reason: tr('dev.restartFailed') };
      }
      intentionalBackendStop = false;
      log(`[dev] 后端已重启，端口 ${result.port}`);
      if (win && !win.isDestroyed()) win.loadURL(`http://127.0.0.1:${result.port}`);
      if (devWin && !devWin.isDestroyed()) {
        devWin.loadURL(`http://127.0.0.1:${result.port}/dev/overview`);
      }
      return { ok: true, port: result.port };
    } catch (e) {
      intentionalBackendStop = false;
      log(`[dev] 重启后端异常：${e && e.message}`);
      return { ok: false, reason: (e && e.message) || tr('dev.restartException') };
    }
  }

  // ==================== 系统托盘（后台运行） ====================
  let tray = null;
  let trayMenu = null;
  let trayBalloonShown = false; // 首次隐藏到托盘时气泡提示一次

  function trayIconPath() {
    return app.isPackaged
      ? path.join(process.resourcesPath, 'tray', 'tray-icon.png')
      : path.join(__dirname, 'tray', 'tray-icon.png');
  }

  /** 从托盘恢复/聚焦主界面（窗口隐藏时重新显示） */
  function showMainWindow() {
    if (win && !win.isDestroyed()) {
      if (win.isMinimized()) win.restore();
      win.show();
      win.focus();
    }
  }

  /** 关闭窗口 → 隐藏到托盘（后台运行），首次给一次气泡提示 */
  function hideToTray() {
    if (!win) return;
    win.hide();
    if (tray && !trayBalloonShown) {
      trayBalloonShown = true;
      try {
        tray.displayBalloon({
          iconType: 'info',
          title: tr('tray.balloonTitle'),
          content: tr('tray.balloonContent'),
        });
      } catch (_) { /* 个别环境不支持气泡提示，忽略 */ }
    }
  }

  /**
   * 真正退出（托盘「退出」/ 闪屏「退出」/「关闭窗口=退出」三条路径共用）：
   * 先优雅停后端（H2 干净落盘），再退出应用；关得慢时主窗口浮出「正在关闭」遮罩。
   */
  function quitApp() {
    if (quitting) return;
    quitting = true;
    intentionalBackendStop = true;
    closeDevWindow(); // 退出时一并关掉开发者窗口，避免退出过程中它还在轮询即将消失的后端
    scheduleClosingOverlay(tr('closing.quitWorld')); // 关得快就不显示，慢才浮出（不制造闪烁）
    stopBackendGracefully().finally(() => {
      // 已关完：撤掉延迟定时器；已显示的遮罩不撤，直接随窗口一起消失（避免闪回主界面）
      if (closeOverlayTimer) { clearTimeout(closeOverlayTimer); closeOverlayTimer = null; }
      intentionalBackendStop = false;
      app.quit();
    });
  }

  function refreshTray() {
    if (!tray) return;
    tray.setToolTip(tr('tray.tooltip'));
    trayMenu = Menu.buildFromTemplate([
      { label: tr('tray.open'), click: () => showMainWindow() },
      { type: 'separator' },
      { label: tr('tray.quit'), click: () => quitApp() },
    ]);
  }

  function createTray() {
    if (tray) return;
    let icon = nativeImage.createFromPath(trayIconPath());
    if (icon.isEmpty()) icon = nativeImage.createFromPath(path.join(__dirname, 'build', 'icon.png'));
    tray = new Tray(icon);
    refreshTray();
    // Windows：左键单击恢复窗口，右键弹出菜单（避免 setContextMenu 吞掉左键事件）
    tray.on('click', () => showMainWindow());
    tray.on('double-click', () => showMainWindow());
    tray.on('right-click', () => tray.popUpContextMenu(trayMenu));
  }

  function applyUiLocale(raw) {
    const next = i18n.normalizeLocale(raw);
    if (!next || next === uiLocale) return uiLocale;
    uiLocale = next;
    saveDesktopSettings();
    if (win && !win.isDestroyed()) win.setTitle(tr('window.mainTitle'));
    if (devWin && !devWin.isDestroyed()) devWin.setTitle(tr('window.devTitle'));
    refreshTray();
    pushUpdaterState();
    return uiLocale;
  }

  // ==================== 更新确认安装（玩家确认后） ====================

  /**
   * 确认安装顺序（U2 核心）：
   *  停后端（H2 干净落盘）→ 备份 data+uploads → 记录待安装标记 → quitAndInstall（静默安装并重启）。
   * 备份失败则中止更新（绝不在无备份时更新）。
   */
  async function confirmInstallAndRestart() {
    // 便携版：不自动安装，引导玩家下载（设计文档 §12）
    if (isPortable) {
      const url = await resolveSiteReleaseUrl();
      if (!url) return { ok: false, reason: tr('updater.releasePageUnavailable') };
      shell.openExternal(url);
      clipboard.writeText(url);
      return { ok: true, portable: true, url };
    }
    if (updaterState.status !== 'downloaded') {
      return { ok: false, reason: tr('updater.notDownloaded') };
    }
    const newVersion = (updaterState.info && updaterState.info.version) || '';

    updaterState.status = 'installing';
    clearUpdaterError();
    pushUpdaterState();
    log(`[updater] 玩家确认安装 v${newVersion}，开始「停后端→备份→安装」`);

    // 1) 优雅停后端（H2 干净落盘）；主动停止不按「意外退出」弹错。
    //    这一步 + 后面的备份都可能要几秒，延迟遮罩负责「别让玩家以为卡死」。
    intentionalBackendStop = true;
    scheduleClosingOverlay(tr('closing.prepareUpdate'));
    await stopBackendGracefully();
    intentionalBackendStop = false;

    // 2) 备份 data+uploads（失败则中止更新）
    let backupDir;
    try {
      backupDir = createPreUpdateBackup(newVersion);
    } catch (e) {
      log(`[updater] 备份失败，中止更新: ${e}`);
      hideClosingOverlay(); // 不更新了：撤掉「正在准备更新」遮罩，把界面还给玩家
      updaterState.status = 'error';
      setUpdaterError('updater.backupFailed', { message: e.message });
      pushUpdaterState();
      return { ok: false, reason: tr('updater.backupFailed', { message: e.message }) };
    }

    if (isDev || mockMode) {
      // 开发冒烟：完整演练「停后端→备份」后，重启后端保持会话可用（不执行真实安装）
      log(`[updater] dev 冒烟模式：备份完成 ${backupDir}，重启后端以继续会话`);
      hideClosingOverlay(); // 会话继续，遮罩必须收起
      backendStarted = false;
      const restart = await startBackend();
      const newPort = restart.ok ? restart.port : null;
      updaterState.status = 'idle';
      pushUpdaterState();
      // 延迟重载窗口，确保本次 invoke 响应先回到渲染进程
      if (newPort && win && !win.isDestroyed()) {
        setTimeout(() => win.loadURL(`http://127.0.0.1:${newPort}`), 800);
      }
      return { ok: true, dev: true, backupDir };
    }

    // 3) 记录待安装标记（供下次启动回滚判定）
    writePendingInstall(newVersion, backupDir);

    // 4) 静默安装并重启（autoInstallOnAppQuit=false 保证顺序已在上方完成）
    try {
      autoUpdater.quitAndInstall(false, true);
    } catch (e) {
      log(`[updater] quitAndInstall 失败: ${e}`);
      updaterState.status = 'error';
      setUpdaterError('updater.installStartFailed', { message: e.message });
      pushUpdaterState();
      return { ok: false, reason: tr('updater.installStartFailed', { message: e.message }) };
    }
    return { ok: true };
  }

  // ==================== U4 SmartScreen 首次运行引导（无签名场景） ====================

  /** 无签名下首次运行展示一屏安全说明（设计文档 §10.2）；标记位防重复 */
  function maybeShowSecurityNotice() {
    if (isDev || isPortable) return; // 开发/便携版无需引导
    const markFile = path.join(updaterDir(), 'security-notice-shown.json');
    if (fs.existsSync(markFile)) return;
    dialog.showMessageBox(win || undefined, {
      type: 'info',
      title: tr('security.title'),
      message: tr('security.message'),
      detail: tr('security.detail'),
      buttons: [tr('security.ack'), tr('security.verify')],
      defaultId: 0,
      cancelId: 0,
    }).then(({ response }) => {
      if (response === 1) {
        resolveSiteReleaseUrl().then((url) => { if (url) shell.openExternal(url); });
      }
      fs.mkdirSync(updaterDir(), { recursive: true });
      fs.writeFileSync(markFile, JSON.stringify({ shownAt: new Date().toISOString(), version: app.getVersion() }));
    });
  }

  // ==================== IPC（preload 桥） ====================

  function registerIpc() {
    ipcMain.handle('holzyn:i18n:get-locale', () => uiLocale);
    ipcMain.handle('holzyn:i18n:set-locale', (_e, code) => applyUiLocale(code));

    // ===== 无边框窗口的自绘标题栏（WindowControls.vue → preload → 这里）=====
    // 窗口是 frame:false，系统按钮不存在；三个动作都必须回主进程执行真实窗口操作。
    // 目标窗口 = 事件来源所在窗口（而不是写死主窗口 win）：
    // 开发者控制台是第二个无边框窗口，它的自绘三键若操作主窗口，最小化/关闭会作用到错误的窗口。
    const winOf = (event) => {
      try {
        const w = BrowserWindow.fromWebContents(event.sender);
        return w && !w.isDestroyed() ? w : null;
      } catch (_) {
        return null;
      }
    };
    ipcMain.handle('holzyn:window:minimize', (event) => {
      const w = winOf(event);
      if (w) w.minimize();
    });
    ipcMain.handle('holzyn:window:toggle-maximize', (event) => {
      const w = winOf(event);
      if (!w) return false;
      if (w.isMaximized()) w.unmaximize();
      else w.maximize();
      return w.isMaximized();
    });
    // 关闭按钮走 win.close()，因此仍然复用既有 close 语义：
    // 「关闭到托盘后台运行」或「关闭=退出（优雅停后端 + 关闭遮罩）」由设置决定。
    ipcMain.handle('holzyn:window:close', (event) => {
      const w = winOf(event);
      if (w) w.close();
    });
    ipcMain.handle('holzyn:window:is-maximized', (event) => {
      const w = winOf(event);
      return !!(w && w.isMaximized());
    });

    // ===== 开发者控制台（独立窗口 + 后端重启）=====
    ipcMain.handle('holzyn:dev:open', (_e, route) => createDevWindow(typeof route === 'string' ? route : '/dev/overview'));
    ipcMain.handle('holzyn:dev:restart-backend', () => restartBackendForDev());
    ipcMain.handle('holzyn:dev:close', () => { closeDevWindow(); return { ok: true }; });

    ipcMain.handle('holzyn:updater:get-state', () => updaterStateSnapshot());
    ipcMain.handle('holzyn:updater:check', () => { checkForUpdate(); return updaterStateSnapshot(); });
    ipcMain.handle('holzyn:updater:confirm-install', () => confirmInstallAndRestart());
    ipcMain.handle('holzyn:updater:open-release-page', async () => {
      const url = await resolveSiteReleaseUrl();
      if (url) await shell.openExternal(url);
      return url || null;
    });
    ipcMain.handle('holzyn:updater:open-data-dir', () => shell.openPath(dataRoot));
    ipcMain.handle('holzyn:updater:set-auto-check', (_e, value) => {
      updaterState.autoCheck = value !== false;
      saveUpdaterSettings();
      return updaterStateSnapshot();
    });
    ipcMain.handle('holzyn:updater:set-channel', (_e, value) => {
      // U3 双通道切换：latest(stable) | beta
      if (value !== 'latest' && value !== 'beta') {
        return { ...updaterStateSnapshot(), error: tr('updater.invalidChannel') };
      }
      updaterState.channel = value;
      saveUpdaterSettings();
      // 重新配置 electron-updater 通道（allowDowngrade 已启用，beta→stable 降级可用）
      if (autoUpdater) {
        autoUpdater.channel = value === 'beta' ? 'beta' : 'latest';
      }
      // 切换后立即触发一次检查，让玩家立刻看到目标通道的最新版本
      checkForUpdate();
      return updaterStateSnapshot();
    });
    ipcMain.handle('holzyn:updater:release-notes', async () => {
      // Read release notes from the configured own-site source through the local backend.
      try {
        const channel = updaterState.channel === 'beta' ? 'beta' : 'latest';
        const data = await fetchBackendJson(`/api/system/update/notes?channel=${channel}`);
        if (data.status === 'unconfigured' || !data.release) return null;
        const release = data.release;
        return {
          tagName: release.tagName,
          name: release.name,
          body: release.body || '',
          publishedAt: release.publishedAt,
          releasePageUrl: safeHttpUrl(release.releasePageUrl) || siteReleasePageUrl,
          installerUrl: safeHttpUrl(release.installerUrl) || siteReleaseInstallerUrl,
        };
      } catch (_) { return null; }
    });
    ipcMain.handle('holzyn:app-version', () => app.getVersion());
    // 桌面端行为（后台运行 / 系统托盘）
    ipcMain.handle('holzyn:desktop:get-settings', () => ({ closeToTray, trayAvailable: !!tray }));
    ipcMain.handle('holzyn:desktop:set-close-behavior', (_e, value) => {
      // 'tray'（关闭→最小化到托盘，后台运行）或 'quit'（关闭→直接退出）
      closeToTray = value !== 'quit';
      saveDesktopSettings();
      return { closeToTray };
    });
    // 启动闪屏：错误态操作（打开日志目录 / 重试启动 / 退出）
    ipcMain.handle('holzyn:splash:open-log-dir', () => shell.openPath(logDir));
    ipcMain.handle('holzyn:splash:retry', () => retryStartup());
    ipcMain.handle('holzyn:splash:quit', () => quitApp());
  }

  // ==================== 启动 ====================

  function scheduleStartupCheck() {
    if (!updaterState.autoCheck) return;
    if (mockMode) {
      setTimeout(mockCheckForUpdate, 4000); // 冒烟：窗口稳定后模拟发现新版
      return;
    }
    if (isDev) return; // Development builds only check when the user asks.
    setTimeout(() => { checkForUpdate(); }, 6000); // 等窗口渲染稳定后再后台检查，不打扰首屏
  }

  app.whenReady().then(async () => {
    app.setAppUserModelId(APP_ID);
    loadUpdaterSettings();
    loadDesktopSettings();
    configureUpdater();
    registerIpc();
    createSplash(); // 点击快捷方式后立即弹出启动闪屏（覆盖后端启动空窗期，给出即时反馈）
    splashLog(tr('splash.log.windowReady'));
    if (splashPreview) {
      runSplashPreview(); // 预览模式：闪屏一直保留在屏幕上（进度循环动画），不启动后端
      return;
    }
    startupRunning = true;
    const onStage = (s) => sendSplashState(stageState(s));
    const onError = (e) => sendSplashState({ state: 'error', ...e });
    const result = await startBackend({ onStage, onError });
    startupRunning = false;
    if (!result.ok) return; // 失败由闪屏内展示（打开日志/重试/退出）；更新回滚路径已在内部退出
    await purgeStaleHttpCache(); // 版本变了先清旧壳页缓存，否则用户看到的还是上一版界面
    createWindow(`http://127.0.0.1:${result.port}`);
    createTray();
    scheduleStartupCheck();
  });

  app.on('window-all-closed', () => {
    // 后台运行模式下窗口是「隐藏」而非关闭，不会走到这里；
    // 仅在「关闭窗口=退出程序」模式下兜底：仍走统一的优雅停后端时序（不再直接 app.quit() 强杀）。
    if (closeToTray) return;
    if (quitting) { app.quit(); return; }
    quitApp();
  });
  app.on('before-quit', () => {
    quitting = true;
    if (splash && !splash.isDestroyed()) splash.destroy();
    splash = null;
    killBackendTree();
  });
  app.on('second-instance', () => {
    if (win) {
      if (win.isMinimized()) win.restore();
      win.show();
      win.focus();
    }
  });
}
