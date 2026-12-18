'use strict';

/**
 * Native locale catalog for the Electron main process and the splash window.
 *
 * The renderer owns the language switch. The main process mirrors it so tray menus,
 * dialogs, splash copy and window titles never disagree with the page. This module
 * is deliberately CommonJS and self-contained: the renderer catalogs live in Vite's
 * ESM graph and must not be shared across the process boundary.
 */

const LOCALES = ['zh-CN', 'en-US'];

const DEFAULT_LOCALE = 'en-US';

const MESSAGES = {
  'zh-CN': {
    'window.mainTitle': 'HolzynActor · 全境众生 · 浮生',
    'window.devTitle': 'HolzynActor · 开发者控制台',
    'window.splashTitle': 'HolzynActor · 启动中',
    'window.backgroundTitle': 'HolzynActor · 后台运行',
    'window.securityTitle': 'HolzynActor · 安全说明',

    'splash.title': '启动中',
    'splash.progressLabel': '启动进度',
    'splash.errorTitle': '启动失败',
    'splash.openLogs': '打开日志目录',
    'splash.retry': '重试',
    'splash.quit': '退出',
    'splash.secondsUnit': '秒',

    'splash.phase.prepare': '准备运行环境',
    'splash.phase.boot': '启动后端服务',
    'splash.phase.data': '加载世界数据',
    'splash.phase.ui': '准备界面',
    'splash.phase.done': '进入世界',

    'splash.log.windowReady': '启动窗口已就绪',
    'splash.log.checkEnv': '检查运行环境',
    'splash.log.envPassed': '运行环境检查通过',
    'splash.log.portReady': '本地服务端口已就绪',
    'splash.log.backendStarted': '后端服务已启动',
    'splash.log.backendReady': '后端服务已就绪',
    'splash.log.backendRestarting': '重新启动后端服务',
    'splash.log.cacheUpdated': '旧版本缓存已更新',
    'splash.log.loadingUi': '加载界面',
    'splash.log.uiReady': '界面已就绪',
    'splash.log.db': '校验世界数据库',
    'splash.log.demo': '准备示例世界',
    'splash.log.ai': '准备 AI 接入层',
    'splash.log.clock': '同步世界时钟',
    'splash.log.engine': '预热世界引擎',

    'error.startFailed': '启动失败',
    'error.backendNotFoundTitle': '未找到后端程序',
    'error.backendNotFoundDetail': '未找到后端程序：\n{path}\n\n请先构建后端（仓库根 build.bat 或 desktop 目录 npm run build:backend）。',
    'error.javaNotFoundTitle': '未找到 Java 运行时',
    'error.javaNotFoundDetail': '未找到 Java 运行时：\n{path}',
    'error.backendSpawnTitle': '无法启动后端进程',
    'error.backendSpawnDetail': '无法启动后端进程：{message}',
    'error.backendExitEarlyTitle': '后端进程提前退出',
    'error.backendExitEarlyDetail': '后端服务在就绪前退出（code={code}）。\n\n日志：{log}',
    'error.backendCrashedDetail': '后端服务意外退出（code={code}）。\n\n日志：{log}',
    'error.backendTimeoutTitle': '后端启动超时',
    'error.backendTimeoutDetail': '后端启动超时（{seconds} 秒未就绪）。\n\n日志：{log}',

    'updater.portableCheckFailed': '便携版更新检查失败：{message}',
    'updater.devNotConfigured': '开发模式未配置 dev-app-update.yml，无法检查更新',
    'updater.moduleUnavailable': '更新模块不可用',
    'updater.invalidChannel': '无效的更新通道',
    'updater.installerNotReady': '自有网站已发布新版本，但安装器更新清单尚未就绪，请前往下载页获取新版本。',
    'updater.releasePageUnavailable': '暂未配置可用的下载页链接',
    'updater.notDownloaded': '更新尚未下载完成，无法安装',
    'updater.backupFailed': '更新前备份失败，已中止更新（{message}）。请检查磁盘空间后重试。',
    'updater.installStartFailed': '启动安装失败：{message}。可稍后重启应用时自动完成安装。',
    'updater.mockNotes': '【本次世界更真实】角色决策更贴近真实动机；对谈记忆更连贯；群聊更自然；世界演化更细腻。',
    'updater.postInstallTitle': 'HolzynActor · 新版本启动失败',
    'updater.postInstallMessageRestored': '新版本 {version} 未能正常启动，您的世界数据已自动恢复到更新前状态。',
    'updater.postInstallMessageAttempted': '新版本 {version} 未能正常启动，您的世界数据已尝试恢复（可能未完全成功，请勿删除备份目录）。',
    'updater.postInstallDetail': '请手动重装上一版本以继续使用：\n{url}\n\n数据备份位置：{backup}',
    'updater.openDownload': '打开下载页',
    'updater.openData': '打开数据目录',
    'updater.acknowledge': '知道了',

    'tray.tooltip': 'HolzynActor · 世界正在后台运行',
    'tray.open': '打开主界面',
    'tray.quit': '退出 HolzynActor',
    'tray.balloonTitle': 'HolzynActor · 后台运行',
    'tray.balloonContent': '窗口已最小化到系统托盘，世界仍在后台运行。点击托盘图标可回到主界面。',

    'closing.quitWorld': '正在关闭世界…',
    'closing.prepareUpdate': '正在准备更新…',
    'closing.hint': '正在安全保存世界数据，请稍候',

    'dev.backendStarting': '后端正在启动中，请稍后再试',
    'dev.backendMissing': '后端进程不存在（可能已在退出流程中）',
    'dev.restartFailed': '后端启动失败，请查看日志',
    'dev.restartException': '重启失败',
    'dev.backendNotReady': '后端尚未就绪',

    'security.title': 'HolzynActor · 安全说明',
    'security.message': '欢迎使用开源世界模拟器 HolzynActor',
    'security.detail': '本软件为开源项目（Apache-2.0），未购买商业代码签名证书，因此 Windows 可能提示「Windows 已保护你的电脑」——这是无签名开源软件的正常现象，不是病毒。\n\n首次安装 / 更新安装时请选择：更多信息 → 仍要运行。\n您可在 GitHub Releases 页面核对每个安装包的 sha512 校验和，确保下载完整、未被篡改。\n\n您的世界数据保存在 %LOCALAPPDATA%\\HolzynActor，安装/更新/卸载均不影响数据。',
    'security.ack': '我已了解，进入世界',
    'security.verify': '打开校验说明页'
  },
  'en-US': {
    'window.mainTitle': 'HolzynActor · All Beings · Fusheng',
    'window.devTitle': 'HolzynActor · Developer Console',
    'window.splashTitle': 'HolzynActor · Starting',
    'window.backgroundTitle': 'HolzynActor · Running in Background',
    'window.securityTitle': 'HolzynActor · Security Notice',

    'splash.title': 'Starting',
    'splash.progressLabel': 'Startup progress',
    'splash.errorTitle': 'Startup failed',
    'splash.openLogs': 'Open log folder',
    'splash.retry': 'Retry',
    'splash.quit': 'Quit',
    'splash.secondsUnit': 's',

    'splash.phase.prepare': 'Preparing environment',
    'splash.phase.boot': 'Starting backend',
    'splash.phase.data': 'Loading world data',
    'splash.phase.ui': 'Preparing interface',
    'splash.phase.done': 'Entering the world',

    'splash.log.windowReady': 'Startup window ready',
    'splash.log.checkEnv': 'Checking runtime',
    'splash.log.envPassed': 'Runtime check passed',
    'splash.log.portReady': 'Local service port ready',
    'splash.log.backendStarted': 'Backend service started',
    'splash.log.backendReady': 'Backend service ready',
    'splash.log.backendRestarting': 'Restarting backend service',
    'splash.log.cacheUpdated': 'Stale cache cleared',
    'splash.log.loadingUi': 'Loading interface',
    'splash.log.uiReady': 'Interface ready',
    'splash.log.db': 'Checking the world database',
    'splash.log.demo': 'Preparing the sample world',
    'splash.log.ai': 'Preparing the AI layer',
    'splash.log.clock': 'Syncing the world clock',
    'splash.log.engine': 'Warming up the world engine',

    'error.startFailed': 'Startup failed',
    'error.backendNotFoundTitle': 'Backend not found',
    'error.backendNotFoundDetail': 'Backend not found:\n{path}\n\nBuild the backend first (run build.bat in the repository root or npm run build:backend in the desktop directory).',
    'error.javaNotFoundTitle': 'Java runtime not found',
    'error.javaNotFoundDetail': 'Java runtime not found:\n{path}',
    'error.backendSpawnTitle': 'Failed to start backend process',
    'error.backendSpawnDetail': 'Failed to start the backend process: {message}',
    'error.backendExitEarlyTitle': 'Backend exited early',
    'error.backendExitEarlyDetail': 'The backend exited before becoming ready (code={code}).\n\nLog: {log}',
    'error.backendCrashedDetail': 'The backend exited unexpectedly (code={code}).\n\nLog: {log}',
    'error.backendTimeoutTitle': 'Backend startup timed out',
    'error.backendTimeoutDetail': 'The backend did not become ready within {seconds} seconds.\n\nLog: {log}',

    'updater.portableCheckFailed': 'Portable update check failed: {message}',
    'updater.devNotConfigured': 'Development mode has no dev-app-update.yml, so updates cannot be checked',
    'updater.moduleUnavailable': 'Update module unavailable',
    'updater.invalidChannel': 'Invalid update channel',
    'updater.installerNotReady': 'The own site has published a new version, but the installer manifest is not ready yet. Use the download page to get it.',
    'updater.releasePageUnavailable': 'No download page link is configured yet',
    'updater.notDownloaded': 'The update has not finished downloading and cannot be installed',
    'updater.backupFailed': 'The pre-update backup failed ({message}); the update was cancelled. Check disk space and try again.',
    'updater.installStartFailed': 'Failed to start the installer: {message}. The installation can finish automatically after the app is restarted later.',
    'updater.mockNotes': 'What is more real in this release: character decisions are closer to real motives, dialogue memory is more coherent, group chat is more natural, and world evolution is finer.',
    'updater.postInstallTitle': 'HolzynActor · New Version Failed to Start',
    'updater.postInstallMessageRestored': 'Version {version} could not start normally. Your world data has been restored to its state before the update.',
    'updater.postInstallMessageAttempted': 'Version {version} could not start normally. A restore of your world data was attempted (it may be incomplete; do not delete the backup folder).',
    'updater.postInstallDetail': 'Reinstall the previous version manually to continue:\n{url}\n\nData backup: {backup}',
    'updater.openDownload': 'Open download page',
    'updater.openData': 'Open data folder',
    'updater.acknowledge': 'Got it',

    'tray.tooltip': 'HolzynActor · World running in background',
    'tray.open': 'Open HolzynActor',
    'tray.quit': 'Quit HolzynActor',
    'tray.balloonTitle': 'HolzynActor · Running in Background',
    'tray.balloonContent': 'The window is minimized to the system tray and the world keeps running. Click the tray icon to return to the main window.',

    'closing.quitWorld': 'Closing the world…',
    'closing.prepareUpdate': 'Preparing the update…',
    'closing.hint': 'Saving world data safely, please wait',

    'dev.backendStarting': 'The backend is still starting; try again shortly',
    'dev.backendMissing': 'No backend process is running (it may already be shutting down)',
    'dev.restartFailed': 'The backend failed to start; check the logs',
    'dev.restartException': 'Restart failed',
    'dev.backendNotReady': 'The backend is not ready yet',

    'security.title': 'HolzynActor · Security Notice',
    'security.message': 'Welcome to HolzynActor, the open-source world simulator',
    'security.detail': 'HolzynActor is an open-source project (Apache-2.0) without a commercial code-signing certificate. Windows may therefore show “Windows protected your PC” — this is normal for unsigned open-source software and is not a virus.\n\nWhen installing or updating, choose More info → Run anyway.\nYou can compare the sha512 checksum of each installer on the GitHub Releases page to confirm that the download is complete and unmodified.\n\nYour world data is stored in %LOCALAPPDATA%\\HolzynActor; installing, updating, or uninstalling never removes it.',
    'security.ack': 'I understand, enter the world',
    'security.verify': 'Open checksum guide'
  }
};

/** Returns a supported code for locale-like input, or an empty string. */
function normalizeLocale(raw) {
  const value = String(raw || '').trim().toLowerCase().replace(/_/g, '-');
  if (!value) return '';
  if (value === 'zh' || value.startsWith('zh-')) return 'zh-CN';
  if (value === 'en' || value.startsWith('en-')) return 'en-US';
  return '';
}

/** Resolves stored preference, then the operating system, then English. */
function resolveLocale(preferred, systemLocale) {
  return normalizeLocale(preferred) || normalizeLocale(systemLocale) || DEFAULT_LOCALE;
}

/** Replaces `{name}` placeholders with values from `params`. */
function formatMessage(template, params) {
  if (!params) return template;
  return String(template).replace(/\{(\w+)\}/g, (whole, name) => {
    const value = params[name];
    return value === undefined || value === null ? whole : String(value);
  });
}

/** Translates one key for a locale, falling back to English and then the key. */
function translate(locale, key, params) {
  const code = normalizeLocale(locale) || DEFAULT_LOCALE;
  const template = (MESSAGES[code] && MESSAGES[code][key])
    || MESSAGES[DEFAULT_LOCALE][key]
    || key;
  return formatMessage(template, params);
}

module.exports = {
  LOCALES,
  DEFAULT_LOCALE,
  MESSAGES,
  normalizeLocale,
  resolveLocale,
  translate
};
