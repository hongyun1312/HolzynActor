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
  view: {
    title: 'World Memory',
    desc: 'Chronicle, entity state and facts',
    actions: {
      addChronicle: 'Add chronicle entry',
      updateEntity: 'Update entity state'
    },
    cards: {
      chronicleCount: 'Chronicle entries',
      activeEntityCount: 'Current entity states',
      entityTotalCount: 'Entity state versions',
      archiveCount: 'Chronicle archive',
      latestChronicle: 'Latest chronicle',
      recentEntityChanges: 'Recent entity changes',
      none: '(none)',
      changeChip: '{type} · {name}: {change}'
    },
    tabs: {
      chronicle: 'World chronicle',
      entity: 'Entity state (three domains)',
      fact: 'World facts',
      item: 'Items and equipment'
    },
    filters: {
      fromDay: 'From day',
      toDay: 'To day',
      entityKey: 'Related entity key (location: gate)',
      importanceAtLeast: 'Importance ≥',
      importanceOption: '≥{value}',
      query: 'Search',
      allTypes: 'All types',
      asOfGameDay: 'As of game day (empty = now)'
    },
    columns: {
      worldDate: 'World date',
      title: 'Title',
      content: 'Content',
      importance: 'Importance',
      entities: 'Entities',
      source: 'Source',
      actions: 'Actions',
      type: 'Type',
      entityKey: 'Entity key',
      currentState: 'Current state',
      recentChange: 'Recent change',
      validWindow: 'Valid window'
    },
    empty: {
      chronicle: 'No chronicle entries yet',
      entity: 'No entity states yet'
    },
    macro: 'Macro',
    detailButton: 'Details',
    historyButton: 'Version chain',
    openEnded: 'present',
    entityTypes: {
      location: 'Location',
      person: 'Person',
      faction: 'Faction',
      fallback: 'Entity'
    },
    sources: {
      instant: 'Instant',
      daily: 'Daily batch',
      consolidation: 'Consolidation',
      manual: 'Manual'
    },
    provenance: {
      chronicle: 'Chronicle',
      event: 'Event',
      manual: 'Manual',
      consolidation: 'Consolidation',
      dialog: 'Dialogue routing'
    },
    detail: {
      title: 'Chronicle entry',
      worldDate: 'World date',
      importance: 'Importance',
      source: 'Source',
      content: 'Content',
      entities: 'Entities',
      eventIds: 'Related event ids',
      weatherSnapshot: 'Weather snapshot',
      weatherEmpty: '— (filled by the time and season system)',
      hourValue: '{hour}:00'
    },
    history: {
      title: 'Entity version chain · {key}',
      currentState: 'Current state',
      fromDay: 'From day {day}',
      toDay: ' to day {day}',
      present: ' (present)'
    },
    add: {
      title: 'Add a chronicle entry',
      gameDay: 'Game day',
      titleLabel: 'Title',
      titlePlaceholder: 'Leave empty to use the first 40 characters',
      content: 'Content',
      contentPlaceholder: 'What happened and what it changed',
      importance: 'Importance',
      entities: 'Entities',
      entitiesPlaceholder: 'JSON array, for example ["location: gate"]',
      cancel: 'Cancel',
      save: 'Save'
    },
    update: {
      title: 'Update entity state (Zep-style invalidation)',
      entityKey: 'Entity key',
      entityKeyPlaceholder: 'location: gate / person:npc:110 / faction: town',
      currentState: 'Current state',
      currentStatePlaceholder: 'Public world state after the change',
      recentChange: 'Recent change',
      recentChangePlaceholder: 'One-line summary of the change (optional)',
      gameDay: 'Game day',
      cancel: 'Cancel',
      save: 'Save'
    },
    messages: {
      loadChronicleFailed: 'Failed to load the chronicle',
      loadEntityFailed: 'Failed to load entity states',
      detailFailed: 'Failed to load details',
      historyFailed: 'Failed to load the version chain',
      contentRequired: 'Content is required',
      chronicleAdded: 'Chronicle entry added',
      addFailed: 'Failed to add the entry',
      entityFieldsRequired: 'Entity key and current state are required',
      entityUpdated: 'Entity state updated; the previous row is archived as invalidated',
      updateFailed: 'Failed to update'
    }
  },
  fact: {
    status: {
      active: 'Active',
      expired: 'Expired',
      void: 'Void',
      all: 'All statuses'
    },
    labels: {
      active: 'Active',
      expired: 'Expired',
      void: 'Void'
    },
    filters: {
      allTypes: 'All types',
      keyword: 'Search fact key, name or state text',
      query: 'Search',
      count: '{count} results'
    },
    types: {
      facility: 'Facility',
      route: 'Route',
      stock: 'Stock',
      prop: 'Prop',
      land: 'Land',
      contract: 'Contract',
      reputation: 'Reputation',
      office: 'Office',
      secret: 'Secret',
      fallback: 'Fact'
    },
    empty: 'No world facts yet; promises made in dialogue, rumours and facility states appear here once written',
    unnamed: '(Unnamed fact)',
    columns: {
      fact: 'Fact',
      type: 'Type',
      status: 'Status',
      visibility: 'Visibility',
      authority: 'Authority',
      version: 'Version',
      location: 'Location',
      updated: 'Updated',
      actions: 'Actions'
    },
    actions: {
      detail: 'Details',
      close: 'Close'
    },
    drawer: {
      unnamed: 'Unnamed fact',
      visibility: 'Visibility: {value}',
      authority: 'Authority: {value}',
      location: 'Location',
      sourceEvent: 'Source event',
      validFrom: 'Valid from',
      validTo: 'Valid to',
      updatedAt: 'Updated',
      permanent: 'Permanent',
      currentState: 'Current state',
      attributes: 'Attributes',
      versions: 'Version chain',
      versionCount: '{count} versions',
      loading: 'Loading…',
      noVersions: 'No version history yet',
      after: 'After',
      before: 'Before',
      delta: 'Delta'
    },
    visibilities: {
      public: 'Public',
      location: 'Same location',
      private: 'Private'
    },
    authorities: {
      engine: 'Engine',
      brain: 'Brain'
    },
    operations: {
      create: 'Create',
      update: 'Update',
      expire: 'Expire',
      void: 'Void'
    },
    messages: {
      loadFailed: 'Failed to load world facts',
      versionsFailed: 'Failed to load the version chain'
    }
  },
  item: {
    holderPlaceholder: 'Choose a character or shelf',
    holderOption: '{name} ({kind} · {count} items)',
    refresh: 'Refresh',
    provision: 'Grant starting supplies',
    holderCount: '{count} holders',
    emptyTitle: 'This world has no items yet.',
    emptyDescLead: 'The item domain may be disabled (',
    emptyDescTail: '), or starting supplies have not been granted. “Grant starting supplies” grants them once per occupation and shop, idempotently.',
    carry: 'Carried items',
    carrySummary: '{layers} stacks · {total} items',
    emptyItems: 'Nothing carried yet',
    columns: {
      item: 'Item',
      quantity: 'Quantity',
      condition: 'Condition',
      category: 'Category',
      slot: 'Slot',
      delta: 'Delta',
      reason: 'Reason',
      direction: 'Direction'
    },
    equipment: 'Equipment',
    equipmentHint: 'Hands and body',
    equipmentDisabled: 'Wear domain disabled',
    emptySlot: 'Empty',
    recentLedger: 'Recent movements',
    ledgerOrder: 'Newest first',
    emptyLedger: 'No movements yet',
    kinds: {
      weapon: 'Weapon',
      food: 'Food',
      drink: 'Drink'
    },
    slots: {
      hand: 'Hand',
      body: 'Body'
    },
    kindsByHolder: {
      location: 'Shelf',
      npc: 'Character',
      other: 'Other'
    },
    reasons: {
      spawn: 'Starting',
      initial: 'Initial',
      craft: 'Craft',
      loot: 'Loot',
      trade: 'Trade',
      gift: 'Gift',
      consume: 'Consume',
      drink: 'Drink',
      decay: 'Decay',
      wear: 'Wear',
      break: 'Break',
      repair: 'Repair'
    },
    produced: 'Source',
    consumed: 'Consumed',
    messages: {
      holdersFailed: 'Failed to load the item list',
      holderFailed: 'Failed to load the inventory',
      provisionSkipped: 'Nothing granted: {reason} (the item or supply switch is off)',
      provisionDone: 'Granted {grants} entries (characters {characters} / locations {locations} / worn {worn})',
      provisionFailed: 'Failed to grant supplies'
    }
  }
}
