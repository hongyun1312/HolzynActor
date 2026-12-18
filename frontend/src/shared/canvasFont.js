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

/**
 * Text sizes for labels drawn on a canvas (G6 nodes, ECharts axes and legends).
 *
 * A canvas draws from numbers, so it cannot read `--fs-*` at runtime; these constants mirror the CSS
 * scale in shared/styles/variables.css and are the only place a canvas size may be written. The
 * tokens gate reports every `fontSize` / `labelFontSize` literal it still finds, which is how the
 * 9px and 10px sizes that sat below the scale floor were tracked down.
 */
export const CANVAS_FONT = Object.freeze({
  /* 11px — `--fs-caption`: floor for badges and axis labels */
  caption: 11,
  /* 12px — `--fs-meta`: legends and secondary axis text */
  meta: 12
})
