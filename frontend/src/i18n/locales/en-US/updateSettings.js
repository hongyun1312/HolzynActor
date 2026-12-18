/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

export default {
  header: {
    title: 'Updates and version',
    descPortable: 'The portable build requires a manual download',
    descAuto: 'Check for and install new versions automatically',
    descBrowser: 'View the current version, check for updates manually and read release notes in the browser'
  },
  check: {
    title: 'Check for updates',
    descPortable: 'Check versions on the official update source',
    descAuto: 'Checks on startup; you confirm before installation',
    descBrowser: 'Check for updates manually through the official update source',
    currentVersion: 'Current version',
    devUnlockTitle: 'Click five times to open developer mode',
    betaTag: 'beta prerelease',
    stableTag: 'stable release',
    portableTag: 'Portable',
    devTag: 'Developer mode',
    devModeLabel: 'Developer mode',
    devModeDesc: 'Direct engine and database access for development only',
    devOpenTitle: 'Opens a separate window in the desktop app or a new tab in the browser (Ctrl+Shift+D)',
    open: 'Open',
    button: 'Check for updates',
    notAvailableTitle: 'You are up to date',
    notAvailableDesc: 'You are running the latest version v{version}; the world is as true as it gets.',
    availableDownloadingTitle: 'New version found, downloading…',
    availableBrowserTitle: 'New version available',
    availableBrowserDesc: 'v{version} has been released. Open the official download page to get it.',
    portableAvailableDesc:
      'Get the latest portable package from the download page: close the app, then extract over the old directory to update. World data is untouched.',
    availableDesc:
      'v{version} was found and is downloading in the background; you confirm the installation once it finishes.',
    downloading: 'Downloading v{version}',
    readyTitle: 'New version ready',
    readyDesc:
      'v{version} has been downloaded. On confirm the app saves the world, exits gracefully, backs up data, installs and restarts.',
    errorTitle: 'Update check failed',
    errorDesc: 'The network is unavailable or the update source failed; retry later.',
    unconfiguredTitle: 'Update service not configured',
    unconfiguredDesc: 'No official update source is configured yet; the current version remains fully usable.',
    preparingTitle: 'Preparing the update…',
    preparingDesc: 'Saving the world and backing up data; the app will restart into the new version.',
    installButton: 'Download and restart to update',
    installHint: 'Data and uploads are backed up automatically before updating, keeping the last three copies',
    downloadPage: 'Open download page',
    portableHint:
      'After downloading the latest portable package: close the app and extract over the old directory; world data under %LOCALAPPDATA% is untouched',
    mockHint:
      '⚠️ Update smoke mode (HOLZYN_UPDATER_MOCK=1): checks and downloads use mock data, and confirming only rehearses the backup flow without quitting the app.'
  },
  whatsNew: {
    title: 'What became more real',
    desc: 'Every release lists its realism changes in the official release notes: decisions closer to real motives, more coherent memory, more natural group chat…',
    loading: 'Fetching release notes…',
    noBody: '(No description)',
    empty: 'No release notes have been published yet; see the official release page for the full history.',
    refresh: 'Refresh notes',
    openReleases: 'Open the official release page…'
  },
  data: {
    title: 'Data and safety',
    beforePath: 'Your world data lives in ',
    afterPath: ' (separate from the install directory), so updates never lose it. Before each update ',
    betweenSources: ' + ',
    afterSources: ' are fully backed up to ',
    afterBackups:
      ' (the last three copies are kept). If the new version fails to start, the backup is restored and manual reinstallation of the previous version is offered.',
    openDataDir: 'Open data directory',
    openReleasePage: 'Download page and version history…'
  },
  preferences: {
    title: 'Update preferences',
    autoCheckLabel: 'Check for updates on startup',
    autoCheckOn: 'Checks silently in the background after each start without interrupting your world',
    autoCheckOff: 'When off, updates are checked manually only',
    channelLabel: 'Update channel',
    channelStable: 'stable (default)',
    channelBeta: 'beta prerelease',
    channelBetaHint:
      'The beta channel delivers prereleases that may be unstable, so you see realism improvements earlier',
    channelStableHint: 'Stable releases only; never interrupt the world with an unstable build',
    betaAlertTitle: 'Beta prerelease channel enabled',
    betaAlertDesc:
      'You will receive prereleases with possibly unstable features. Switching back to stable is a downgrade and does not affect data, since backups still run before updates.'
  },
  background: {
    title: 'Background running',
    desc: 'Closing the window can keep the app in the system tray while the world keeps advancing unattended. Click the tray icon to return, and use Exit in the tray menu to end the app.',
    closeBehaviorLabel: 'When closing the window',
    closeTray: 'Minimize to tray (keep running)',
    closeQuit: 'Quit the app',
    trayHint:
      'Closing the window keeps the world running in the background; click the tray icon to return and use Exit in the tray menu to end the app',
    quitHint: 'Closing the window quits the app and stops the world; choose "Minimize to tray" to keep it running',
    browserAlertTitle: 'This setting applies in the desktop app only',
    browserAlertDesc:
      'This is a browser or development environment with no system tray; the setting takes effect in the installed desktop build.'
  },
  messages: {
    traySaved: 'Background running enabled: closing the window minimizes to the tray and the world keeps running',
    quitSaved: 'Background running disabled: closing the window quits the app',
    closeFailed: 'Failed to save the background running setting; retry',
    autoCheckEnabled: 'Automatic update checks on startup enabled',
    autoCheckDisabled: 'Automatic update checks on startup disabled',
    switchTitle: 'Switch update channel',
    betaConfirm:
      'Switching to the beta channel delivers prereleases that may be unstable, so you see realism improvements earlier. Continue?',
    stableConfirm:
      'Switching back to stable delivers stable releases only. If the current version is newer than the latest stable, the update is a downgrade; data is still backed up first and your world is unaffected. Continue?',
    switchConfirm: 'Switch',
    cancel: 'Cancel',
    switchedToBeta: 'Switched to the beta channel; checking for updates…',
    switchedToStable: 'Switched back to stable; checking for stable updates…',
    tapAgain: 'Click once more…',
    devUnlockTitle: '⚠️ Unlock developer mode',
    devUnlockBody:
      'Developer mode unlocks direct parameter edits, direct database reads, raw AI call text and one-click backend restarts:\n· Changes take effect immediately on world behaviour, needs and AI routing\n· Some actions trigger real AI calls and costs\n· Invalid values can make world data inconsistent\n\nThe entry stays at the bottom of this settings page and can be removed with "Hide developer entry". Unlock?',
    devUnlockConfirm: 'I understand the risk, unlock',
    devUnlocked: 'Developer mode unlocked: the entry is at the bottom',
    installTitle: 'Confirm update',
    installBody:
      'The app saves the current world and exits gracefully, then backs up data, installs the new version and restarts. Continue?',
    installConfirm: 'Save and update',
    installLater: 'Later',
    smokeDone: 'Smoke run complete: backup created at {dir}. Developer mode does not install for real.',
    installFailed: 'The update could not start: {reason}',
    unknownReason: 'Unknown reason',
    reasons: {
      desktopUnavailable: 'desktop shell unavailable',
      callFailed: 'call failed'
    }
  }
}
