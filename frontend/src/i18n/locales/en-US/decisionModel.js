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
    title: 'Decision model',
    desc: 'Run the decision model locally or remotely'
  },
  run: {
    title: 'Run mode',
    desc: 'Local: weights and runtime are downloaded into the local data directory and listen only on 127.0.0.1, with no network calls or usage cost; the first start is slower. Remote API: point to your own deployed decision service (independent of the text and embedding models in API configuration).',
    modes: {
      local: {
        name: 'Run locally',
        desc: 'Weights and runtime are downloaded locally; offline inference with no usage cost'
      },
      api: {
        name: 'Use a remote API',
        desc: 'Use a deployed decision service with no download, billed per request'
      },
      text: {
        name: 'Use the default text model',
        desc: 'Run no decision model: the current default text model scores candidates for normalization and is billed as text tokens'
      }
    },
    tags: {
      localReady: 'Local ready',
      configured: 'Configured',
      textReady: 'Text model ready',
      notConfigured: 'No text model',
      offline: 'Offline ready',
      noDownload: 'No download'
    },
    serviceAddress: 'Service address',
    serviceAddressHint:
      'Root address of the decision service without a specific endpoint path; the adapter appends the endpoint.',
    adapter: 'Adapter',
    adapterOption: '{name} ({protocol})',
    adapterHint:
      'Determines the request and response shape: open-source implementations use different fields, and a wrong choice fails to parse and falls back.',
    localPort: 'Local port',
    localPortHint: 'Default {port}; pick a free port when this one is taken.',
    model: 'Model',
    modelOptionMissing: '{name} (not installed)',
    modelHint:
      'Only one local decision service runs at a time; switching models stops the old process before starting the new one.',
    enableLocal: 'Enable local model',
    enableApi: 'Save and enable',
    enableText: 'Enable text decision mode',
    textModelHint:
      'Default text model: {model}. Results keep the boolean / choice / score contract and existing sampling rules.',
    textModelMissing: 'No usable default text model yet. Add one under API configuration first.',
    endpointReady: 'Ready: {url}',
    endpointLocalStopped:
      'The local service is not running; the decision layer falls back to the text model rather than using wrong results silently',
    endpointRemote: 'Remote: {url}',
    endpointMissing: 'No service address yet; the decision layer is unavailable',
    endpointText: 'Default text model: {model}',
    endpointTextMissing: 'The default text model is not ready; text decisions are unavailable'
  },
  local: {
    title: 'Local deployment',
    desc: 'Download and install: weights come from Hugging Face and the runtime (a Python virtual environment) lives in the local data directory, separate from the installer, with nothing left behind on uninstall. A mainland mirror is preferred there; both buttons install the same files.',
    refresh: 'Refresh',
    disabledTitle: 'Local deployment is disabled by the server',
    disabledDesc:
      'holzyn.actor.ai.decision.local.enabled=false in the configuration file, so downloading and starting are unavailable.',
    loading: 'Reading the model list…',
    running: 'Running',
    installed: 'Installed',
    notInstalled: 'Not installed',
    size: 'Size',
    protocol: 'Protocol',
    license: 'License',
    port: 'Port',
    cancel: 'Cancel',
    start: 'Start',
    stop: 'Stop',
    uninstall: 'Uninstall',
    current: 'Currently used',
    mirrorDownload: 'Download from the mirror',
    officialDownload: 'Download from the official source',
    projectHome: 'Project homepage',
    notSupported: 'This model cannot be deployed locally; use the remote API instead.',
    status: {
      notInstalled: 'Not installed',
      downloading: 'Downloading weights',
      verifying: 'Verifying files',
      provisioning: 'Installing runtime',
      installed: 'Ready',
      starting: 'Starting',
      running: 'Running',
      stopped: 'Stopped',
      error: 'Failed'
    }
  },
  info: {
    title: 'Runtime information',
    desc: 'Download and runtime logs stay in the local data directory; check the tail of the log first when something fails.',
    dataDir: 'Data directory',
    diskUsage: 'Disk usage',
    currentMode: 'Current mode',
    localMode: 'Local',
    remoteMode: 'Remote API',
    textMode: 'Default text model',
    endpoint: 'Active endpoint',
    endpointNotReady: 'Not ready (the decision layer falls back)',
    textNotReady: 'No usable default text model',
    pythonTitle: 'Local deployment requires Python 3.10+ on this machine',
    pythonDesc:
      'Installation prefers the system Python to create an isolated virtual environment without touching the global one. Without Python, install it first or use the remote API mode. The first download is about 1-5 GB depending on the model.',
    detailTitle: 'Install details and custom command for the current model',
    weightsDir: 'Weights directory',
    venvDir: 'Virtual environment',
    python: 'Python',
    installState: 'Install state',
    installStateDone: 'Installed',
    installStateMissing: 'Not installed',
    customHintLead:
      'Custom launch command (empty uses the default). If an official script is renamed or its arguments change, use this as a fallback command, for example ',
    customHintTail: '.',
    customPlaceholder: 'Empty = use the adapter command',
    saveCommand: 'Save command'
  },
  messages: {
    loadFailed: 'Failed to read the decision model list',
    addressRequired: 'Enter the decision service address first (for example https://decision.example.com/v1)',
    switchedLocal: 'Switched to local mode',
    switchedRemote: 'Switched to the remote API',
    switchedText: 'Switched to default text model decisions',
    switchFailed: 'Failed to switch the run mode',
    officialTitle: 'Download from the official source',
    officialBody:
      'The official source is often unreachable or slow from mainland networks and may stall for a long time. If it stalls, cancel and use the mainland mirror. Continue?',
    officialContinue: 'Continue',
    officialUseMirror: 'Use the mirror',
    downloadStarted: 'Started downloading {name}; progress appears below',
    downloadStartFailed: 'Failed to start the download',
    cancelRequested: 'Cancellation requested; stopping the task…',
    cancelFailed: 'Failed to cancel',
    started: '{name} started on this machine',
    startFailed: 'Failed to start',
    stopped: 'Local decision service stopped',
    stopFailed: 'Failed to stop',
    uninstallTitle: 'Uninstall model',
    uninstallBody:
      'Uninstalling {name} deletes local weights and the virtual environment (about {size}); it must be downloaded again later. Continue?',
    uninstallConfirm: 'Uninstall',
    cancel: 'Cancel',
    uninstalled: 'Uninstalled',
    uninstallFailed: 'Failed to uninstall',
    customSaved: 'Custom command saved',
    customRestored: 'Default launch command restored',
    saveFailed: 'Failed to save',
    autoStartFailed: '{name} is installed but failed to start automatically: {error}',
    manualStart: 'Click Start manually',
    modelFallback: 'Decision model'
  }
}
