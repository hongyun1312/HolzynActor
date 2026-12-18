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
  ariaLabel: 'Getting started guide',
  skip: 'Skip guide',
  prev: 'Back',
  next: 'Next',
  finish: 'Get started',
  defaultName: 'this world',
  steps: {
    welcome: {
      title: 'Create a world first',
      desc: 'Each world has its own setting, characters and time, and they stay separate.'
    },
    enter: {
      title: 'Enter a world',
      descLoading: 'Reading your worlds…',
      descEmpty: 'There are no worlds in the gallery yet; create one with "New world" first.',
      descReady: 'Click the card for "{name}" to enter.',
      ctaCreate: 'Create a world →',
      ctaEnter: 'Enter "{name}" →'
    },
    clock: {
      title: 'The world stays still by default',
      desc: 'Turn on "World running" for it to advance; "Advance one round" moves only one game hour.'
    },
    talk: {
      title: 'Talk to characters',
      desc: 'Open "Dialogue" in the sidebar to find someone to talk to; the world pauses at this moment during dialogue.',
      cta: 'Go to dialogue →'
    },
    done: {
      title: 'You are all set',
      desc: 'Press Ctrl + K at any time to find pages or commands.'
    }
  }
}
