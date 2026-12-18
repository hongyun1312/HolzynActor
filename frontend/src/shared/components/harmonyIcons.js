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
 * HarmonyOS icon registry, covering the full HarmonyOS_Icons set.
 *
 * Imports the extracted SVGs from src/assets/icons as raw text with `?raw`, and maps
 * Element Plus icon names to HarmonyOS file names so HIcon can resolve either form.
 *
 * Extraction rewrote every `fill="#000000"` to `fill="currentColor"`, so icons inherit
 * the surrounding text colour and follow both themes and the accent.
 *
 * The set has no sun, moon, globe, book, gauge, key or chart glyph. Approximations in
 * use: sun and moon to ic_public_brightness variants, wand to ic_public_highlight,
 * gauge to ic_public_home, knowledge to ic_public_albums, world clock to
 * ic_public_worldclock, API to ic_public_security and usage to ic_public_view_list.
 *
 * ic_public_spinner holds a downward triangle, not a spinner: nothing maps to it, and
 * dropdown carets use the dedicated arrow_down and arrow_up glyphs instead.
 */
import ic_public_add from '@/assets/icons/ic_public_add.svg?raw'
import ic_public_about from '@/assets/icons/ic_public_about.svg?raw'
import ic_public_albums from '@/assets/icons/ic_public_albums.svg?raw'
import ic_public_arrow_down from '@/assets/icons/ic_public_arrow_down.svg?raw'
import ic_public_arrow_left from '@/assets/icons/ic_public_arrow_left.svg?raw'
import ic_public_arrow_right from '@/assets/icons/ic_public_arrow_right.svg?raw'
import ic_public_arrow_up from '@/assets/icons/ic_public_arrow_up.svg?raw'
import ic_public_back from '@/assets/icons/ic_public_back.svg?raw'
import ic_public_brightness from '@/assets/icons/ic_public_brightness.svg?raw'
import ic_public_brightness_filled from '@/assets/icons/ic_public_brightness_filled.svg?raw'
import ic_public_clock from '@/assets/icons/ic_public_clock.svg?raw'
import ic_public_close from '@/assets/icons/ic_public_close.svg?raw'
import ic_public_comments from '@/assets/icons/ic_public_comments.svg?raw'
import ic_public_connection from '@/assets/icons/ic_public_connection.svg?raw'
import ic_public_contacts from '@/assets/icons/ic_public_contacts.svg?raw'
import ic_public_copy from '@/assets/icons/ic_public_copy.svg?raw'
import ic_public_delete from '@/assets/icons/ic_public_delete.svg?raw'
import ic_public_download from '@/assets/icons/ic_public_download.svg?raw'
import ic_public_drawer from '@/assets/icons/ic_public_drawer.svg?raw'
import ic_public_edit from '@/assets/icons/ic_public_edit.svg?raw'
import ic_public_file from '@/assets/icons/ic_public_file.svg?raw'
import ic_public_folder from '@/assets/icons/ic_public_folder.svg?raw'
import ic_public_gps from '@/assets/icons/ic_public_gps.svg?raw'
import ic_public_highlight from '@/assets/icons/ic_public_highlight.svg?raw'
import ic_public_home from '@/assets/icons/ic_public_home.svg?raw'
import ic_public_message from '@/assets/icons/ic_public_message.svg?raw'
import ic_public_more from '@/assets/icons/ic_public_more.svg?raw'
import ic_public_ok from '@/assets/icons/ic_public_ok.svg?raw'
import ic_public_pause from '@/assets/icons/ic_public_pause.svg?raw'
import ic_public_play from '@/assets/icons/ic_public_play.svg?raw'
import ic_public_ring from '@/assets/icons/ic_public_ring.svg?raw'
import ic_public_refresh from '@/assets/icons/ic_public_refresh.svg?raw'
import ic_public_search from '@/assets/icons/ic_public_search.svg?raw'
import ic_public_security from '@/assets/icons/ic_public_security.svg?raw'
import ic_public_send from '@/assets/icons/ic_public_send.svg?raw'
import ic_public_settings from '@/assets/icons/ic_public_settings.svg?raw'
import ic_public_spinner from '@/assets/icons/ic_public_spinner.svg?raw'
import ic_public_time from '@/assets/icons/ic_public_time.svg?raw'
import ic_public_upload from '@/assets/icons/ic_public_upload.svg?raw'
import ic_public_upload_filled from '@/assets/icons/ic_public_upload_filled.svg?raw'
import ic_public_view_list from '@/assets/icons/ic_public_view_list.svg?raw'
import ic_public_worldclock from '@/assets/icons/ic_public_worldclock.svg?raw'
import ic_gallery_map_all from '@/assets/icons/ic_gallery_map_all.svg?raw'

/** HarmonyOS file name to SVG text; keys omit the .svg suffix */
export const HARMONY_ICONS = {
  ic_public_add,
  ic_public_about,
  ic_public_albums,
  ic_public_arrow_down,
  ic_public_arrow_left,
  ic_public_arrow_right,
  ic_public_arrow_up,
  ic_public_back,
  ic_public_brightness,
  ic_public_brightness_filled,
  ic_public_clock,
  ic_public_close,
  ic_public_comments,
  ic_public_connection,
  ic_public_contacts,
  ic_public_copy,
  ic_public_delete,
  ic_public_download,
  ic_public_drawer,
  ic_public_edit,
  ic_public_file,
  ic_public_folder,
  ic_public_gps,
  ic_public_highlight,
  ic_public_home,
  ic_public_message,
  ic_public_more,
  ic_public_ok,
  ic_public_pause,
  ic_public_play,
  ic_public_refresh,
  ic_public_ring,
  ic_public_search,
  ic_public_security,
  ic_public_send,
  ic_public_settings,
  ic_public_spinner,
  ic_public_time,
  ic_public_upload,
  ic_public_upload_filled,
  ic_public_view_list,
  ic_public_worldclock,
  ic_gallery_map_all
}

/** Element Plus icon name to HarmonyOS file name, so callers can pass either form */
export const ELEMENT_TO_HARMONY = {
  Plus: 'ic_public_add',
  InfoFilled: 'ic_public_about',
  Delete: 'ic_public_delete',
  Clock: 'ic_public_clock',
  MagicStick: 'ic_public_highlight',
  Highlight: 'ic_public_highlight',
  Refresh: 'ic_public_refresh',
  CopyDocument: 'ic_public_copy',
  VideoPlay: 'ic_public_play',
  VideoPause: 'ic_public_pause',
  Location: 'ic_public_gps',
  Loading: 'ic_public_refresh',
  Setting: 'ic_public_settings',
  Back: 'ic_public_back',
  Check: 'ic_public_ok',
  Edit: 'ic_public_edit',
  AlarmClock: 'ic_public_time',
  Bell: 'ic_public_ring',
  Connection: 'ic_public_connection',
  Send: 'ic_public_send',
  Odometer: 'ic_public_home',
  ChatDotRound: 'ic_public_message',
  Earth: 'ic_public_worldclock',
  User: 'ic_public_contacts',
  Reading: 'ic_public_albums',
  ArrowDown: 'ic_public_arrow_down',
  ArrowUp: 'ic_public_arrow_up',
  ArrowLeft: 'ic_public_back',
  ArrowRight: 'ic_public_arrow_right',
  Fold: 'ic_public_arrow_left',
  Expand: 'ic_public_arrow_right',
  Sunny: 'ic_public_brightness',
  Moon: 'ic_public_brightness_filled',
  Key: 'ic_public_security',
  Document: 'ic_public_file',
  DataAnalysis: 'ic_public_view_list',
  Close: 'ic_public_close',
  Download: 'ic_public_download',
  Upload: 'ic_public_upload',
  Search: 'ic_public_search',
  MoreFilled: 'ic_public_more',
  UploadFilled: 'ic_public_upload_filled',
  FolderOpened: 'ic_public_folder',
  // Names registered after three call sites rendered an empty gap for missing entries
  Collection: 'ic_public_albums', // world book entries reuse the knowledge icon
  EditPen: 'ic_public_edit', // author note field
  Warning: 'ic_public_ring', // no triangle glyph in the set, ring stands in
  // Map location markers for the world sandbox, from ic_gallery_map_all
  MapLocation: 'ic_gallery_map_all',
  LocationFilled: 'ic_gallery_map_all'
}
