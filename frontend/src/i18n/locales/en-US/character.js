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
 * Character module labels and fixed notices.
 *
 * Character names, profiles, memories and relationship prose are world data. This catalog
 * only holds interface text.
 */
export default {
  memory: {
    selectCharacter: 'Select a character on the left to see details',
    sections: {
      long: 'Long-term memory',
      core: 'Core memory',
      working: 'Working memory',
      govern: 'Governance'
    },
    hints: {
      long: 'Generated automatically from dialogue; importance 3 and above enters long-term memory',
      core: 'Always injected into context; add blocks manually or let AI evolve them through dialogue',
      working: 'A hot buffer during a session, consolidated into long-term memory when it ends',
      govern: 'Archive volume, version chains and decision records, read-only'
    },
    governance: {
      title: 'Memory governance health',
      archiveTotal: 'Archive volume',
      archiveSub: 'By reason {reasons} · restored {restored}',
      versionChains: 'Version chains',
      tier: 'Tiers L1/L2/L3',
      tierSub: 'L2: semantic {semantic} · episodic {episodic} · reflection {reflection} · plan {plan} · summary {summary}',
      decisionTitle: 'Decisions and coordination',
      empty: 'No records yet. Foresight appears when a character meets resource, relationship or location stimuli; negotiation appears when goals conflict.',
      foresight: 'Foresight',
      hasCandidates: 'Has candidates',
      noCandidates: 'No candidates',
      conflict: 'Conflict negotiation',
      contesting: 'Contests “{resource}” vs {opponent}',
      stateDelta: 'State deltas',
      resolutionTakeover: 'Take over',
      resolutionNegotiated: 'Negotiated',
      resolutionWait: 'Wait for fallback',
      noChange: 'No change',
      separator: '; '
    },
    extract: 'Extract now',
    injectionPreview: 'Injection preview',
    maintenance: 'Maintenance',
    noMemories: 'No memories yet; a few rounds of dialogue generate them automatically',
    importance: 'Importance {value}',
    editVersion: 'Edit (version +1)',
    alwaysInjected: 'Always injected into context',
    newCoreBlock: 'New core block',
    baselineTitle: 'Static baseline (from profile, mind and relationships)',
    coreEmpty:
      'No core blocks yet. Identity comes from the static baseline; add blocks manually or let AI evolve them through dialogue',
    editableByUser: 'User-editable only',
    editableByAgent: 'Agent-editable',
    workingHint: 'A hot buffer, consolidated into long-term memory when the session ends',
    workingEmpty: 'No active working items',
    suggestedImportance: 'Suggested importance {value}',
    fuzzHint: 'Experiential memories blur over time; importance decides how sleep handles them',
    fuzzEmpty: 'No short-term blurred memories',
    fuzzPercent: 'Blurred {value}%',
    retrievalCount: 'Retrieved {value} times',
    distilledTo: 'Distilled → L2 #{id}',
    recheckAt: 'Recheck at {time}',
    fuzzNowTitle: 'Blur once now (ignore the Ebbinghaus interval)',
    fuzzNow: 'Blur',
    originalLabel: 'Original: ',
    coreBlockKeys: {
      identity: 'Identity',
      personality: 'Personality',
      beliefs: 'Core beliefs',
      values: 'Values',
      goals: 'Long-term goals',
      relations: 'Key relationships'
    },
    hitTypes: {
      semantic: 'Semantic',
      episodic: 'Episodic',
      reflection: 'Reflection',
      plan: 'Plan',
      fallback: 'Memory'
    },
    workingTypes: {
      draft: 'Draft',
      task: 'Task',
      context: 'Context',
      perception: 'Perception'
    },
    fuzzStatuses: {
      active: 'Blurring',
      distilled: 'Distilled to L2',
      archived: 'Archived'
    },
    memoryTypes: {
      summary: 'Summary',
      fact: 'Fact',
      experience: 'Experience',
      reflection: 'Reflection',
      plan: 'Plan',
      fallback: 'Memory'
    },
    hitScore: 'Importance {importance} · Score {score}',
    scenarios: {
      dialog: 'Dialogue',
      decision: 'Decision',
      perception: 'Perception',
      reflection: 'Reflection'
    },
    dialog: {
      editCoreBlock: 'Edit core block',
      newCoreBlock: 'New core block',
      blockKey: 'Block key',
      blockKeyPlaceholder: 'Choose a standard key or enter a custom: key',
      blockName: 'Display name',
      blockNamePlaceholder: 'For example, Core beliefs (optional; defaults to the key or standard name)',
      content: 'Content',
      coreContentPlaceholder:
        'Core block content (up to 400 characters, always injected; for example: Home comes before everything)',
      importance: 'Importance',
      importanceHint: 'Sets always-injected order; higher importance goes first',
      agentEdit: 'Agent self-editing',
      allowAgentEdit: 'Allow AI self-editing',
      readonlyBlock: 'User-editable only (read-only block)',
      editMemory: 'Edit memory (version increment)',
      editMemoryHint:
        'Saving creates a new version (version+1) and archives the old one as superseded; readers use the latest version.',
      memoryContentPlaceholder: 'Memory content (the old version is archived as superseded)',
      injectionTitle: 'Memory injection preview',
      queryPlaceholder: 'Retrieval query (decision or perception context, optional)',
      totalTokens: 'Total {tokens} tokens · Scenario {scenario}',
      emptyInjection: 'Nothing to show: this character has no injectable memories in any segment',
      stale: 'May be stale',
      injectionHint:
        'Choose a scenario and select Preview to see the actual combination and token budget for dialogue, decisions, perception or reflection.'
    },
    messages: {
      injectionFailed: 'Injection preview failed',
      maintenanceConfirm:
        'Run maintenance now (L1 working-memory TTL cleanup and consolidation plus archive age scan, retention rollover and second cleanup)?',
      maintenanceDone: 'Maintenance finished: {steps} steps',
      maintenanceFailed: 'Maintenance failed',
      blockKeyRequired: 'Choose or enter a block key',
      contentRequired: 'Core block content is required',
      coreUpdated: 'Core block updated (version +1)',
      coreCreated: 'Core block created (always injected into context)',
      coreSaveFailed: 'Failed to save the core block',
      coreDeleteConfirm: 'Delete core block “{name}”? It will no longer be always injected.',
      deleteTitle: 'Confirm delete',
      coreDeleted: 'Core block deleted',
      coreDeleteFailed: 'Failed to delete the core block',
      coreArchiveConfirm:
        'Archive core block “{name}”? It moves to cold storage, is no longer always injected, and stays searchable and restorable.',
      archiveTitle: 'Confirm archive',
      coreArchived: 'Core block archived ({count})',
      coreArchiveFailed: 'Failed to archive the core block',
      memoryContentRequired: 'Memory content is required',
      memoryUpdated: 'Memory updated (version +1, old version archived)',
      memoryUpdateFailed: 'Failed to update the memory',
      memoryArchiveConfirm:
        'Archive this memory? It moves to cold storage, stops being injected for this character, and stays searchable and restorable.',
      memoryArchived: 'Memory archived ({count})',
      memoryArchiveFailed: 'Failed to archive the memory',
      memoryDeleteConfirm: 'Delete this {kind}? It will no longer be injected into later dialogue.',
      memoryDeleted: 'Deleted',
      extractDone: 'Extraction finished: {count} new facts',
      extractFailed: 'Extraction failed',
      triggerFailed: 'Failed to trigger',
      fuzzTriggered: 'Blurred (fuzz_level increased)',
      fuzzNotTriggered: 'Not triggered (status is not active)'
    }
  },
  persona: {
    dimensions: {
      identity: 'Identity and society',
      appearance: 'Appearance and constitution',
      physio: 'Physiological baseline',
      personality: 'Temperament and personality',
      values: 'Values and motivation',
      ability: 'Ability and knowledge',
      voice: 'Language and expression',
      habits: 'Habits and daily life',
      experience: 'Experience and trauma',
      development: 'Development, genetics and lineage',
      mask: 'Social mask'
    },
    fields: {
      identity: {
        aliases: 'Aliases and nicknames',
        identity_title: 'Title or office',
        social_class: 'Social class',
        livelihood: 'Livelihood',
        property_house: 'Residence',
        property_land: 'Land',
        property_land_unit: 'Land unit',
        property_stores: 'Stored grain',
        property_stores_unit: 'Grain unit',
        property_cash: 'Cash',
        property_cash_unit: 'Currency unit',
        property_heirlooms: 'Heirlooms',
        property_notes: 'Property notes',
        reputation: 'Reputation (circle → description/0-1)',
        status_tags: 'Status tags'
      },
      appearance: {
        height_cm: 'Height (cm)',
        build: 'Build',
        posture: 'Posture',
        face_features: 'Facial features',
        hair: 'Hair and beard',
        attire_style: 'Clothing style',
        voice_timbre: 'Voice timbre',
        scent: 'Scent',
        strength: 'Strength',
        endurance: 'Endurance',
        agility: 'Agility',
        balance: 'Balance',
        senses_vision: 'Vision',
        senses_hearing: 'Hearing',
        senses_smell: 'Smell',
        senses_taste: 'Taste',
        senses_touch: 'Touch',
        illnesses: 'Illnesses',
        disabilities: 'Disabilities',
        constitution_weaknesses: 'Constitution weaknesses',
        appearance_notes: 'Appearance notes'
      },
      physio: {
        chronotype: 'Chronotype',
        sleep_need_hours: 'Sleep needed (hours)',
        sleep_quality: 'Sleep quality',
        meal_cycle_hours: 'Meal interval (hours)',
        meals_per_day: 'Meals per day',
        metabolism: 'Metabolism',
        pain_tolerance: 'Pain tolerance',
        thirst_tolerance: 'Thirst tolerance',
        cold_tolerance: 'Cold tolerance',
        heat_tolerance: 'Heat tolerance',
        fertility_state: 'Fertility',
        libido: 'Libido',
        alcohol_tolerance: 'Alcohol tolerance',
        stimulants: 'Stimulants (tobacco, tea, etc.)',
        excretion_regularity: 'Excretion regularity',
        sweat_tendency: 'Sweating tendency',
        physio_notes: 'Physiology notes'
      },
      personality: {
        ocean_openness: 'Openness',
        ocean_conscientiousness: 'Conscientiousness',
        ocean_extraversion: 'Extraversion',
        ocean_agreeableness: 'Agreeableness',
        ocean_neuroticism: 'Neuroticism',
        temperament_type: 'Temperament type',
        attachment_style: 'Attachment style',
        emotion_thresholds_anger: 'Anger threshold',
        emotion_thresholds_fear: 'Fear threshold',
        emotion_thresholds_joy: 'Joy threshold',
        emotion_thresholds_sadness: 'Sadness threshold',
        emotion_recovery: 'Emotional recovery',
        impulse_control: 'Impulse control',
        cognitive_style: 'Cognitive style',
        risk_preference: 'Risk preference',
        time_orientation: 'Time orientation',
        traits_summary: 'Traits summary'
      },
      values: {
        value_weights: 'Value weights (key → 0-1)',
        core_fears: 'Core fears',
        core_desires: 'Core desires',
        moral_bottom_lines: 'Moral bottom lines (never do)',
        life_goals: 'Life goals (long-term)',
        current_goals: 'Current goals',
        regrets: 'Life regrets'
      },
      ability: {
        skills: 'Skill proficiency (key → 0-10)',
        knowledge_domains: 'Knowledge domains',
        knowledge_blind_spots: 'Knowledge blind spots',
        literacy: 'Literacy and language',
        talents: 'Talents',
        cognitive_ceiling: 'Cognitive ceiling (key → description)',
        secrets: 'Secrets'
      },
      voice: {
        sentence_length: 'Sentence length',
        register: 'Register',
        speech_rate: 'Speech rate',
        pitch: 'Pitch',
        address_habits: 'Address habits (target → form of address)',
        catchphrases: 'Catchphrases',
        dialect: 'Dialect',
        taboo_topics: 'Taboo topics',
        silence_tendency: 'Silence tendency',
        rhetoric_preference: 'Rhetorical preference',
        written_vs_spoken: 'Written vs. spoken difference',
        vocabulary_keys: 'Vocabulary traits'
      },
      habits: {
        schedule: 'Schedule (per time slot)',
        sleep_habits: 'Sleep habits',
        quirks: 'Quirks',
        micro_movements: 'Micro-movements',
        food_preferences: 'Food preferences',
        addictions: 'Addictions (tobacco, tea, alcohol…)',
        ritual_behaviors: 'Ritual behaviors'
      },
      experience: {
        origin: 'Origin',
        key_events: 'Key events (event entries)',
        traumas: 'Traumas (event + triggers)',
        honors: 'Honors',
        unresolved_knots: 'Unresolved knots'
      },
      development: {
        stage: 'Current stage code',
        stage_entered_game_second: 'Stage entered at (game seconds)',
        genome: 'Genome loci (key → value)',
        epigenetic_marks: 'Epigenetic marks',
        lineage: 'Lineage (key → description)',
        capacity_curve_peak_age: 'Peak capacity age',
        capacity_curve_current_ratio: 'Current capacity ratio 0-1',
        death_risk_baseline_annual: 'Baseline annual mortality 0-1'
      },
      mask: {
        context_suppression: 'Context suppression (key → 0-1)',
        allowed_expressions: 'Allowed expressions (context → list)',
        forbidden_expressions: 'Forbidden expressions (context → list)',
        breaches: 'Mask breaches (trigger → suppression delta)'
      }
    },
    options: {
      chronotype: {
        early_bird: 'Early bird (sleep 21–5)',
        intermediate: 'Intermediate (sleep 22–6)',
        night_owl: 'Night owl (sleep 24–8)'
      },
      metabolism: {
        slow: 'Slow',
        normal: 'Normal',
        fast: 'Fast'
      },
      risk_preference: {
        low: 'Low',
        medium: 'Medium',
        high: 'High'
      }
    },
    errors: {
      jsonNotObject: '{key}: JSON must be an object',
      jsonParseFailed: '{key}: JSON could not be parsed ({message})'
    },
    tab: {
      emptyDesc: 'The character’s identity, personality and goals',
      edit: 'Edit character profile (11 dimensions)',
      versionHistory: 'Version history'
    },
    editor: {
      header: 'Character profile editor (11 dimensions · G1b)',
      currentVersion: 'Current version v{version}',
      emptyTitle: 'This character has no 11-dimension profile yet',
      emptyDesc: 'A profile is required before editing or rolling back versions',
      generate: 'Generate character profile with AI',
      completeTooltip:
        'Fill only truly empty dimensions (existing ones are kept); no AI calls when nothing is missing',
      complete: 'Complete missing dimensions with AI',
      versionHistory: 'Version history',
      regenerateAll: 'Regenerate all with AI',
      regenerating: 'AI is regenerating the 11-dimension profile…',
      saveHint: 'Saving bumps the version by 1 and writes some dimensions back to their modules',
      emptyDimTitle: 'This dimension is currently empty',
      emptyBadge: 'Empty',
      selectDimension: 'Select a dimension on the left to edit',
      backToForm: 'Back to form',
      rawJson: 'Raw JSON',
      deleteFieldPlaceholder: 'Leave empty to delete this field',
      selectPlaceholder: 'Select',
      addOnEnter: 'Press Enter to add an item',
      keyPlaceholder: 'Key (for example village / before_authority)',
      valuePlaceholder: 'Value',
      contextKeyPlaceholder: 'Context code',
      expressionPlaceholder: 'Allowed or forbidden expression',
      agePlaceholder: 'Age',
      eventPlaceholder: 'Event (for example: at 13, went up the mountain with father to gather herbs)',
      traumaEventPlaceholder: 'Traumatic event',
      triggerPlaceholder: 'Trigger (optional)',
      breachPlaceholder: 'Mask breach trigger (for example, alcohol)',
      addRow: '+ Add row',
      addContext: '+ Add context',
      addEvent: '+ Add event',
      addTrauma: '+ Add trauma',
      addBreach: '+ Add breach',
      noFields: 'This dimension has no form fields; switch to Raw JSON to edit it',
      jsonHint:
        'Whole-dimension JSON with snake_case keys. On save this JSON replaces the dimension; switching back to form mode makes the form authoritative.',
      saveWithVersion: 'Save (new version v{version})',
      unnamed: 'Unnamed character',
      notSet: 'Not set',
      errorSeparator: '; ',
      saveInvalid: 'Profile JSON validation failed: {errors}',
      saved: 'Saved as v{version}',
      saveFailed: 'Failed to save',
      completeDone: 'AI completion finished; now at v{version}',
      completeNone: 'No dimensions were missing, or completion failed (kept existing dimensions; you can retry)',
      completeFailed: 'AI completion failed',
      regenerated: 'Regenerated; now at v{version}',
      regenerateInvalid: 'AI output did not produce a valid 11-dimension profile (see server logs)',
      regenerateFailed: 'Failed to regenerate'
    },
    archive: {
      emptyDimension: '(No content in this dimension)',
      ui: {
        noProfile: 'This character has no 11-dimension profile yet',
        versionBadge: 'Version {version}',
        sourceBadge: 'Source: {source}',
        copyText: 'Copy 11-dimension text',
        renderMissingTitle:
          'The server did not return rendered 11-dimension text (personaRenderText is empty)',
        renderMissingDesc:
          'Each dimension shows its raw JSON instead. Confirm the backend is on the G1a contract (CharacterCardVO.personaRenderText).',
        rawDimTitle: 'Raw JSON for this dimension',
        rawJsonTitle:
          'Raw JSON (persona_json, schema v{version}, the original 11-dimension profile)',
        kindNotes: {
          persona: 'All fields in this dimension live in the profile (persona_json)',
          module:
            'This dimension is authoritative in an existing module (for example physiological baseline in actor_state); the profile keeps no duplicate and renders a projection',
          mixed: 'The main fields live in existing modules; only fields without an owner go in the profile'
        },
        unnamed: 'Unnamed character',
        copied: 'Copied the 11-dimension rendered text',
        copyFailed: 'Copy failed; select the text manually in the Raw JSON panel'
      },
      source: {
        ai_bootstrap: 'AI bootstrap',
        ai: 'AI generated',
        manual: 'Manual edit',
        edited: 'Manual edit',
        imported: 'Imported',
        dev: 'Developer baseline sample',
        migrated: 'Migrated'
      },
      scene: {
        character_card_gen: 'Character profile generation',
        persona_bootstrap_fill_a: 'AI bootstrap · part one',
        persona_bootstrap_fill_b: 'AI bootstrap · part two',
        manual: 'Manual edit',
        baseline_fixture: 'Baseline fixture'
      }
    }
  },
  physio: {
    selectCharacter: 'Select a character on the left to see details',
    sourceHint:
      'Internal state comes from actor_npc_state (driven hourly by the world engine and written back on decisions); lower needs are more urgent',
    noStateTitle: 'No internal state data yet',
    noStateDesc: 'Needs and emotions appear as the world advances',
    urgentTitle: 'Urgent state · level {level}',
    urgentSub: 'The NPC will handle this need first and may interrupt the current action',
    cards: {
      needs: 'Physiological needs',
      extended: 'Extended needs',
      mood: 'Mood and emotion',
      meta: 'State metadata'
    },
    need: {
      hunger: 'Hunger',
      thirst: 'Thirst',
      energy: 'Energy',
      fatigue: 'Fatigue',
      bladder: 'Bladder',
      health: 'Health',
      hygiene: 'Hygiene',
      social: 'Social',
      fun: 'Fun',
      comfort: 'Comfort',
      mood: 'Mood'
    },
    needLevel: {
      low: 'Urgent',
      mid: 'Low',
      ok: 'Fine'
    },
    envModifier: 'Environment mood modifier: ',
    emotion: {
      label: 'Dominant emotion',
      intensity: 'Intensity',
      aiAssessed: 'AI assessed',
      aiAssessedTitle: 'Explicitly assessed by AI',
      values: {
        calm: 'Calm',
        happy: 'Happy',
        angry: 'Angry',
        sad: 'Sad',
        fearful: 'Fearful',
        surprised: 'Surprised',
        disgusted: 'Disgusted'
      }
    },
    pad: {
      title: 'PAD emotion dimensions',
      pleasure: 'Pleasure P',
      arousal: 'Arousal A',
      dominance: 'Dominance D'
    },
    meta: {
      npcType: 'NPC type',
      special: 'Special NPC',
      crowd: 'Resident NPC',
      ref: 'Reference',
      gameTime: 'Game time',
      lastEat: 'Last ate',
      lastSleep: 'Last slept',
      updated: 'Updated'
    },
    history: {
      title: 'State history curve (M4)',
      sampleInfo: '{count} samples · per game hour · keeps {max}',
      empty: 'No history samples yet; the curve appears as the world engine advances',
      urgent: 'Urgent Lv{level}',
      mild: 'Mild 30',
      strong: 'Strong 15'
    },
    mood: {
      low: 'Low',
      fair: 'Fair',
      good: 'Good',
      great: 'Great'
    },
    gameHour: 'Day {day} {hour}:00'
  },
  view: {
    protagonist: 'Protagonist',
    commonType: 'Regular',
    specialType: 'Special',
    generateCard: 'Generate character profile',
    regenerate: 'Regenerate',
    versionHistory: 'Version history',
    charDialog: {
      editTitle: 'Edit character',
      createTitle: 'New character',
      name: 'Name',
      namePlaceholder: 'Character name (required)',
      detail: 'Details',
      detailPlaceholder:
        'Describe the character in full: background, personality, abilities, relationships, speech style, quotes, goals and unresolved knots. AI will follow this strictly and may add but never omit when generating the 11-dimension profile.',
      importance: 'Importance',
      protagonist: 'Protagonist',
      advanced: 'Advanced options (title, type, location; all optional)',
      title: 'Title',
      titlePlaceholder: 'For example, Imperial Archmage',
      type: 'Type',
      location: 'Location',
      locationPlaceholder: 'Pick from the place table or enter freely (normalized on save)',
      autoGen: 'Generate character profile',
      autoGenHint: 'Generate the 11-dimension profile from the worldview and details right after saving',
      autoGenSuffix: ' and generate profile',
      nameRequired: 'Enter a character name',
      detailRequired:
        'Enter the character details; AI generates the 11-dimension profile strictly from them and may add but never omit',
      saved: 'Character saved',
      saveFailed: 'Failed to save'
    },
    cardDialog: {
      title: 'Edit character profile · {name}',
      hintTitle: 'The editor belongs to G1b and is not open yet',
      hintDesc:
        'This dialog is a placeholder entry for G1b (its button is disabled). Profiles are stored as the 11-dimension v2 contract (schema_version=2 + dims{...}); the backend dispatches each dimension to its authoritative store on submit.',
      saveNewVersion: 'Save as a new version',
      savedNewVersion: 'Character profile saved as new version v{version}'
    },
    versions: {
      title: 'Character profile version history · {name}',
      hint: 'The actor_profile_revision table is live (G1b): every save (AI bootstrap, AI completion, manual edit or rollback) appends a snapshot; rollback saves old content as a new version and keeps incrementing the version.',
      empty: 'No version records',
      current: '· Current',
      view: 'View',
      rollback: 'Roll back to this version',
      loadFailed: 'Failed to load versions',
      rollbackDone: 'Rolled back to v{version} and saved as new version v{newVersion}',
      rollbackFailed: 'Rollback failed',
      drawerTitle: 'Version history (append-only)',
      drawerEmpty: 'No version history yet — characters created before the version table have only the current version',
      currentTag: 'Current'
    },
    editorSaved: 'Character profile updated: v{version}',
    quotedName: '“{name}”',
    cast: {
      title: 'Generate characters with AI',
      desc: 'AI reads this project’s worldview, decides who should live in this world, generates each name, identity, faction, occupation and deep profile, and writes them into the character list. Characters must fit the existing worldview and places; existing names are skipped and your hand-made characters are never overwritten.',
      stages: '{done}/{total} stages · {status}',
      failedTitle: 'Generation did not finish',
      failedDesc: 'Close this dialog and try again; characters already generated are kept.',
      generating: 'Generating…',
      regenerateBatch: 'Generate another batch',
      start: 'Start generation',
      current: {
        generatingWithLabel: 'Generating: {label}',
        generating: 'Generating…',
        done: 'Characters generated',
        interrupted: 'Generation interrupted',
        canceled: 'Generation canceled',
        taskFailed: 'Task creation failed',
        creating: 'Creating task…',
        ready: 'Ready'
      },
      status: {
        running: 'Generating; do not close the app',
        succeeded: 'Written to the character list',
        failed: 'Generation failed',
        canceled: 'Canceled',
        notStarted: 'Not started',
        pending: 'Pending'
      }
    },
    messages: {
      loadCharsFailed: 'Failed to load characters',
      generatedProfile: '{label} profile generated',
      generateFailed: 'Failed to generate',
      allProfilesReady: 'All characters already have profiles; nothing to regenerate 🎉',
      generateAllDone: 'Bulk generation finished: {ok}/{total} succeeded',
      generateAllDoneSkipped:
        'Bulk generation finished: {ok}/{total} succeeded, {skipped} characters with profiles skipped',
      generateAllItemFailed: '{name} failed to generate: {message}',
      deleteCharacterConfirm: 'Delete character “{name}”?',
      deleteTitle: 'Confirm delete',
      deleted: 'Character deleted',
      castCreateFailed: 'Failed to create the character generation task',
      castDone: 'Characters generated and written to the list'
    }
  },
  tabs: {
    labels: {
      overview: 'Overview',
      card: 'Character profile (11 dimensions)',
      memory: 'Memory',
      goalplan: 'Goals and plans',
      state: 'State',
      topology: 'Relationship topology',
      personamask: 'Personality and mask'
    },
    selectCharacter: 'Select a character on the left to see details',
    personaMask: {
      hint: 'O6 G3: every 30 game days, on a stage crossing or after major events, personality shifts are assessed (AI decision plus programmatic clamping with evidence); the mask suppresses real emotions by context to form expressed PAD (breaches loosen it, long periods without breaches harden it). Data source: /api/debug/growth/*.',
      refresh: 'Refresh',
      shiftTitle: 'Personality shift log (latest 20)',
      columns: {
        trigger: 'Trigger',
        dimension: 'Dimension',
        field: 'Field',
        delta: 'Δ',
        change: 'Change',
        source: 'Source',
        reason: 'AI reason / fallback note'
      },
      shiftsEmpty: 'No shift records yet (zero shifts before 30 game days or without enough evidence)',
      maskTitle: 'Social mask: real vs expressed PAD',
      realLabel: 'Inner real emotion',
      expressedLabel: 'Expressed emotion (mask performance)',
      padValue: 'Pleasure {pleasure} · Arousal {arousal} · Dominance {dominance}',
      maskColumns: {
        context: 'Context',
        suppression: 'Suppression (preset → effective)',
        allowed: 'Allowed expressions',
        forbidden: 'Forbidden expressions'
      },
      maskEmpty:
        '(No runtime mask rows yet; without breaches or hardening, suppression and lists come from the profile’s 11th dimension)',
      source: {
        ai: 'AI decision',
        programmatic: 'Programmatic',
        breach: 'Breach'
      }
    }
  },
  goals: {
    selectCharacter: 'Select a character on the left to see details',
    hint: 'Goals feed the active current-goals block injected into perception (first two active); today’s plan gives actions direction (generated by the world engine at day boundaries and decisions)',
    generate: 'Generate goals with AI',
    create: 'New goal',
    empty: 'No goals yet; choose Generate goals with AI or New goal',
    edit: 'Edit',
    complete: 'Complete',
    abandon: 'Abandon',
    delete: 'Delete',
    meta: 'Priority {priority} · Created {created}',
    ended: 'Priority {priority} · Created {created} · Ended {finished}',
    planTitle: 'Today’s plan',
    planEmpty: 'No plan for today yet. The world engine generates one at day boundaries or on decisions (mechanism or AI, stored as memory flow kind=plan).',
    dailyActivity: 'Daily activity',
    dialog: {
      editTitle: 'Edit goal',
      createTitle: 'New goal',
      title: 'Goal title',
      titlePlaceholder: 'One line, for example: Mend the friendship with an old friend (required)',
      description: 'Goal description',
      descriptionPlaceholder: 'Background, motive and success criteria (optional, 40–80 characters is ideal)',
      priority: 'Priority',
      priorityHint: 'Higher-priority goals are injected into perception first',
      save: 'Save'
    },
    status: {
      active: 'Active',
      done: 'Done',
      abandoned: 'Abandoned'
    },
    planState: {
      walk: 'On the road',
      stop: 'Paused / working',
      talk: 'Socializing',
      rest: 'Resting',
      idle: 'Idle'
    },
    messages: {
      generated: 'Generated {count} goals',
      generatedNone: 'No new goals generated (an active goal may exist, or the AI budget is unavailable)',
      generateFailed: 'Failed to generate goals',
      titleRequired: 'Enter a goal title',
      saved: 'Goal saved',
      saveFailed: 'Failed to save',
      statusUpdated: 'Goal marked “{status}”',
      updateFailed: 'Failed to update',
      deleteConfirm: 'Delete goal “{title}”?',
      deleteTitle: 'Confirm delete',
      deleted: 'Goal deleted'
    }
  },
  overview: {
    selectCharacter: 'Select a character on the left to see details',
    fields: {
      name: 'Name',
      title: 'Title',
      type: 'Type',
      protagonist: 'Protagonist',
      location: 'Location',
      importance: 'Importance',
      age: 'Age',
      stage: 'Life stage',
      tier: 'Thinking tier',
      profile: '11-dimension profile'
    },
    commonType: 'Regular',
    specialNpc: 'Special NPC',
    yes: 'Yes',
    no: 'No',
    landed: 'Placed',
    ageYears: '{age} years old',
    deceased: 'Deceased',
    infant: 'Infancy',
    profileGenerated: 'Generated',
    profileMissing: 'Not generated',
    detailLabel: 'Details',
    detailTooltip:
      'The original free-text description entered when creating the character. The structured 11-dimension profile is on the Character profile tab.',
    detailExpand: 'Show all',
    detailCollapse: 'Collapse',
    viewProfile: 'View 11-dimension profile →',
    editProfile: 'Edit profile',
    tierLabels: {
      dormant: 'Dormant (no AI calls)',
      ambient: 'Thinks occasionally',
      focus: 'Deep thinking in real time'
    }
  },
  list: {
    title: 'NPC characters ({count})',
    generate: 'AI generate',
    add: 'New',
    filterPlaceholder: 'Filter by type',
    specialNpc: 'Special NPC',
    commonType: 'Regular',
    empty: 'No characters yet; choose New to add one',
    protagonist: 'Protagonist',
    edit: 'Edit',
    delete: 'Delete',
    generateAll: 'Generate all character profiles'
  },
  topology: {
    relationState: {
      stranger: 'Stranger',
      acquaintance: 'Acquainted',
      friend: 'Friend',
      intimate: 'Intimate',
      rival: 'Rival',
      hostile: 'Hostile',
      unformed: 'Not evolved'
    },
    clusterType: {
      family: 'Clan',
      cult: 'Cult',
      guild: 'Guild',
      community: 'Community',
      adhoc: 'Ad hoc group',
      blood: 'Blood family',
      occupation: 'Trade',
      community_detected: 'Interaction circle',
      unknown: 'Uncategorized'
    },
    groupRole: {
      leader: 'Leader',
      elder: 'Elder',
      core: 'Core',
      member: 'Member',
      affiliate: 'Affiliate'
    },
    clusterSource: {
      group: 'World core · group membership',
      family: 'World core · blood lineage',
      detected: 'Relationship network · community detection',
      occupation: 'Occupation grouping',
      unknown: 'Uncategorized'
    },
    clusterDefaults: {
      unnamedGroup: 'Unnamed organization',
      sameFamily: 'Same family',
      detected: 'Interaction circle · {name}',
      unnamed: 'Unnamed',
      uncategorized: 'Uncategorized'
    },
    freshness: {
      none: 'No recent interaction',
      today: 'Today',
      yesterday: 'Yesterday',
      days: '{count} days ago',
      weeks: '{count} weeks ago',
      months: '{count} months ago',
      years: '{count} years ago'
    },
    count: '{nodes} nodes · {edges} relationships',
    countWithTotal: '{base} (all {nodes}/{edges})',
    layouts: {
      nebula: 'Nebula',
      community: 'Clusters',
      force: 'Force-directed',
      concentric: 'Importance rings',
      radial: 'Person-centred',
      lanes: 'Cluster lanes'
    },
    toolbar: {
      layoutTitle: 'Switch layout (different views of the same data)',
      searchPlaceholder: 'Search characters, occupations, groups or circles',
      searchHits: '{count} matches',
      filterTitle: 'Filter relationships and characters',
      filter: 'Filter',
      resetAll: 'Reset all',
      centeredOn: 'Centred on “{name}”',
      unlimited: 'Any',
      hops: '{count} hops',
      relationType: 'Relationship type',
      allTypes: 'All types',
      relationState: 'Relationship state',
      allStates: 'All states',
      minStrength: 'Minimum interaction strength',
      strengthHint: 'Strength = |affinity| × 0.6 + trust × 0.4 — a bitter enemy and a close friend are both “strong”',
      characterType: 'Character type',
      npc: 'NPC',
      crowd: 'Residents',
      ghost: 'To be added',
      circles: 'Circles',
      displayOptions: 'Display options',
      show: 'Display',
      hulls: 'Circle hulls',
      minimap: 'Minimap',
      grid: 'Dot grid',
      skyGridHint: 'Nebula replaces the dot grid with a night sky; switching layouts restores it',
      draggable: 'Drag nodes freely',
      skyDragHint: 'Nebula always allows dragging: drag a star and neighbors within two hops follow, then settle on release',
      edgeLabels: 'Relationship labels',
      smart: 'Smart',
      all: 'All',
      selected: 'Selected',
      none: 'None',
      edgeLabelsHint: 'Smart shows labels when there are few edges; with many edges only the selected or hovered one is labelled',
      legend: 'Legend',
      realtime: 'Live (relationship changes appear immediately)',
      view: 'View',
      viewTitle: 'View actions (fit, fullscreen, export)',
      fit: 'Fit view (back to the whole graph)',
      fullscreen: 'Fullscreen',
      exitFullscreen: 'Exit fullscreen',
      exportPng: 'Export as PNG',
      manage: 'Manage relationships (manual edits and AI refinement)',
      defaultGenerate: 'Identify relationships with AI'
    },
    layoutDescriptions: {
      nebula: 'Nebula: each group drifts as a cloud; drag one star to move its neighbors',
      community: 'Block by circle; see how the world splits into groups first',
      force: 'Pull and push by closeness; see the overall structure',
      concentric: 'Concentric rings by importance; see the distribution of attention (no circle hulls)',
      radial: 'Layers by hop distance around the highest-degree character (no circle hulls)',
      lanes: 'Horizontal lanes per circle; easier to read when relationships are dense'
    },
    generate: {
      character: 'Complete {name}’s relationships with AI',
      characterFallback: 'Complete relationships with AI',
      projectAdd: 'Add project-wide relationships with AI',
      projectIdentify: 'Identify project-wide relationships with AI'
    },
    live: {
      off: 'Live updates off',
      on: 'Live connected',
      connecting: 'Connecting live…',
      disconnected: 'Live not connected'
    },
    messages: {
      loadFailed: 'Failed to load the relationship topology',
      selectCharacter: 'Select a character on the left first, or use the global topology page to generate project-wide relationships',
      confirmProject: 'This project already has relationship data. Choose how to generate:\nRebuild clears the whole project relationship table and regenerates it;\nSupplement keeps existing relationships and only appends new ones.',
      confirmCharacter: 'Character “{name}” already has relationship data. Choose how to generate:\nRebuild clears this character’s relationships and regenerates them;\nSupplement keeps existing relationships and only appends new ones.',
      modeTitle: 'Generation mode',
      rebuild: 'Rebuild and generate',
      supplement: 'Supplement',
      noRelationsFound: 'AI found no relationships; improve the worldview and character details, then try again',
      generateFailed: 'Relationship generation failed',
      saved: 'Saved {count} relationships',
      saveFailed: 'Failed to save',
      relationUpdated: 'Relationship updated',
      relationAdded: 'Relationship created',
      saveRelationFailed: 'Failed to save',
      deleteConfirm: 'Delete relationship “{from} → {to} ({type})”?',
      deleteTitle: 'Delete relationship',
      unknown: 'unknown',
      delete: 'Delete',
      cancel: 'Cancel',
      edgeLabel: '{from} → {to} ({type})',
      edgeFallback: 'Relationship',
      deleted: 'Relationship deleted',
      deleteFailed: 'Failed to delete',
      bidirectionalConfirm:
        'This is a bidirectional relationship with {count} records: {items}. Deleting removes both directions.',
      bidirectionalTitle: 'Delete bidirectional relationship',
      deleteAll: 'Delete all',
      deletedCount: 'Deleted {count} relationships',
      refineDone: 'AI refinement finished: affinity {affinity} · trust {trust} · {state}',
      refineFailed: 'AI refinement failed'
    },
    legend: {
      title: 'Legend and filters',
      clusters: 'Circles (click to see only that group)',
      clusterTitle: '{label} · {type} · source: {source}{size}',
      people: ' · {count} people',
      clusterNote: 'Circle sources: {summary}',
      types: 'Relationship types (click to see only that type)',
      more: '{count} more types (use Filter to view)',
      howToRead: 'How to read this graph',
      npc: 'NPC (solid circle)',
      crowd: 'Resident (thin circle)',
      ghost: 'To be added (dashed circle, exists only in the relationship table)',
      size: 'Larger circle = more important / more relationships',
      edgeStrong: 'Thicker line = stronger interaction (deep hate and great love are both thick)',
      edgeFaint: 'Fainter line = longer since the last interaction',
      edgeBoth: 'Double arrow = bidirectional relationship (merged into one line)',
      tips: 'Drag to pan · scroll to zoom · click to select · double-click to focus · right-click to edit/delete · Esc to deselect',
      sourceItem: '{count} from {source}',
      noData: '—'
    },
    dock: {
      details: 'Details',
      expand: 'Expand details',
      collapse: 'Collapse details',
      unnamed: 'Unnamed',
      protagonist: 'Protagonist',
      crowd: 'Resident',
      ghost: 'To be added',
      noCluster: 'Not in any circle',
      relationCount: '{count} relationships',
      ghostNote: 'The relationship table references “{name}”, but no character profile or resident has that name. Once added, the backend links it by name to existing relationships.',
      supplement: 'Add this character',
      profile: 'Profile',
      locate: 'Locate',
      locateTitle: 'Locate in the graph',
      clusterSource: 'Circle source: {source}',
      clusterSize: ' · {count} people',
      relations: 'Relationships ({count})',
      add: 'Add',
      empty: 'This character has no recorded relationships. Add one manually or let AI identify them from the world.',
      trust: 'Trust {trust}',
      strength: 'Interaction strength {strength}',
      editTitle: 'Edit relationship',
      refineTitle: 'Refine with AI (recompute affinity, trust and state from recent interactions)',
      deleteTitle: 'Delete relationship',
      bidirectional: 'Bidirectional: each direction has one record; open to inspect them',
      bidirectionalCount: '{count} records',
      ranking: 'Influence ranking',
      rankingSub: 'Ranked by PageRank · click to locate in the graph',
      emptyWorld: 'This world has no character data yet.',
      unclustered: 'No circle',
      degree: 'Degree {count}',
      hint: 'The canvas shows structure; this dock shows people. Select a character to see their profile and relationships.',
      dirBoth: 'Bidirectional relationship (merged)',
      dirOut: 'To them',
      dirIn: 'From them',
      metaFamily: 'Family',
      metaGroup: 'Affiliation',
      metaRole: 'Role',
      metaOccupation: 'Occupation',
      metaTitle: 'Title',
      metaLocation: 'Location',
      metaStage: 'Life stage',
      metaAge: 'Age',
      metaImportance: 'Importance'
    },
    page: {
      noCharactersTitle: 'This project has no characters yet',
      noCharactersDesc: 'At least one character is required to draw the graph',
      loadFailedTitle: 'Failed to load relationship data',
      previewTitle: 'Relationships identified by AI (preview before saving)',
      previewEmpty: 'AI found no relationships; refine the world or character details and try again.',
      selectAll: 'Select all / none',
      selectedCount: '{checked}/{total} selected',
      ghostHint: 'This character has not been created yet (to be added)',
      confirmSave: 'Save ({count})',
      exportNotReady: 'Export failed: the canvas is not ready',
      exportFailed: 'Export failed: {error}',
      exported: 'PNG exported',
      unknownError: 'unknown error',
      fullscreenUnsupported: 'Fullscreen is not supported in this environment',
      fileName: 'relationship-topology-{timestamp}.png',
      allProject: 'Complete all project relationships with AI',
      imageDecodeFailed: 'Image decoding failed'
    },
    canvas: {
      emptyTitle: 'No characters match the current filters',
      emptyDesc: 'Loosen the filters or clear the search',
      relationshipChange: 'Relationship change',
      clusterCount: '{count} circles',
      clusterHint: '{count} circles · source priority: world-core membership',
      searchHits: '{count} search hits',
      egoCenter: 'Centred on “{name}” {hops}',
      hopsUnlimited: '(any number of hops)',
      hops: '{count} hops',
      clear: 'Clear'
    },
    edit: {
      titleEdit: 'Edit relationship',
      titleCreate: 'New relationship',
      from: 'From',
      to: 'To',
      fromPlaceholder: 'Choose the source (NPC / resident / to be added)',
      toPlaceholder: 'Choose the target character',
      relationType: 'Relationship type',
      relationTypePlaceholder: 'e.g. mentor / close friend / rival (max 50 characters)',
      description: 'Description',
      descriptionPlaceholder: 'Relationship description (optional)',
      affinity: 'Affinity',
      affinityHint: '-100 hate to 100 love',
      trust: 'Trust',
      state: 'State',
      statePlaceholder: 'Computed from affinity and trust',
      stateAuto: 'Automatic (from affinity and trust)',
      save: 'Save',
      nodeResident: 'Resident',
      nodeGhost: 'To add',
      nodeNpc: 'NPC',
      nodeSpecial: 'Special',
      nodeLabel: '{name} ({tag})'
    },
    notice: {
      title: 'No relationships recorded yet',
      text: 'The graph groups characters by real world-core affiliations (organization, bloodline, occupation) into {count} circles. First see who belongs together, then add relationships; once any exist, edges are drawn by interaction strength and freshness.',
      generate: 'Let AI identify relationships from the world',
      dismiss: 'Got it'
    },
    manage: {
      title: 'Character relationships',
      add: 'New relationship',
      hint: 'Affinity rises and falls with interactions; edit manually or refine with AI',
      empty: 'No relationship data yet; use “Identify relationships with AI”',
      from: 'From',
      relation: 'Relationship',
      to: 'To',
      affinity: 'Affinity',
      trust: 'Trust',
      lastInteraction: 'Last interaction',
      actions: 'Actions',
      unknown: 'unknown',
      edit: 'Edit',
      refine: 'AI refine',
      delete: 'Delete'
    },
    contextMenu: {
      edit: 'Edit relationship',
      refine: 'Refine relationship with AI',
      remove: 'Delete relationship',
      addFrom: 'Add a relationship starting at “{name}”',
      add: 'New relationship',
      centerOn: 'View centred on “{name}”'
    },
    node: {
      protagonist: 'Protagonist',
      ghost: 'To add'
    },
    tooltip: {
      bidirectional: 'Bidirectional relationship (merged into one edge; expand to see both raw records)',
      description: 'Description',
      clickEdgeHint: 'Click to inspect both sides · right-click to edit or delete',
      protagonist: 'Protagonist',
      ghostNote: 'The relationship table references this character, but no profile or resident has matching data. Click the right-side dock to add the profile.',
      cluster: 'Circle',
      occupation: 'Occupation',
      title: 'Title',
      relationshipCount: '{count} relationships',
      importance: 'Importance',
      clickNodeHint: 'Click to open the profile and relationship list in the right dock'
    }
  }
}
