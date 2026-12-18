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
 * Maps fixed backend values to display keys.
 *
 * Those Chinese values are wire values used for matching and persistence; they are never
 * rendered directly. World-authored text does not go through this file.
 */

const WEATHER_KEYS = {
  晴: 'sunny',
  sunny: 'sunny',
  雨: 'rainy',
  rainy: 'rainy',
  rain: 'rainy',
  雪: 'snowy',
  snowy: 'snowy',
  snow: 'snowy',
  阴: 'overcast',
  overcast: 'overcast',
  cloudy: 'overcast'
}

const SEASON_KEYS = {
  spring: 'spring',
  春季: 'spring',
  summer: 'summer',
  夏季: 'summer',
  autumn: 'autumn',
  秋季: 'autumn',
  winter: 'winter',
  冬季: 'winter'
}

const CATEGORY_KEYS = {
  民居: 'residential',
  residential: 'residential',
  商铺: 'shop',
  shop: 'shop',
  工坊: 'workshop',
  workshop: 'workshop',
  公共: 'public',
  public: 'public',
  生产: 'production',
  production: 'production',
  水工: 'waterworks',
  waterworks: 'waterworks',
  自然: 'natural',
  natural: 'natural',
  landmark: 'landmark',
  store: 'store',
  farm: 'farm',
  road: 'road',
  other: 'other'
}

export function weatherConditionLabel(value, t) {
  const raw = String(value ?? '').trim()
  if (!raw) return ''
  const key = WEATHER_KEYS[raw]
  return key ? t(`home.weather.condition.${key}`) : raw
}

export function seasonLabel(value, t) {
  const raw = String(value ?? '').trim()
  if (!raw) return ''
  const key = SEASON_KEYS[raw]
  return key ? t(`home.evolution.seasons.${key}`) : raw
}

export function mapCategoryLabel(value, t) {
  const raw = String(value ?? '').trim()
  if (!raw) return ''
  const key = CATEGORY_KEYS[raw]
  return key ? t(`home.map.selection.categories.${key}`) : raw
}
