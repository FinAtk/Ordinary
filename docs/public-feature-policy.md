# Public feature policy

Ordinary supports deliberate use rather than enforcing a single lifestyle. The personal development profile can remain sparse while other users enable useful capabilities. Defaults must be quiet, reversible and accessible.

## Feature tiers

- Core: home, reliable app access, people, local search, organiser, file access, clock and safe native system handoffs. No mandatory proprietary account.
- Optional first-class tools: camera and gallery, calculator and conversion, local music, podcasts, audiobooks, voice notes, reader, accessibility widgets, work tools, weather, travel, domestic controls, and supported service integrations. Availability does not imply inclusion on Home. Let the owner choose installed apps and relevant shortcuts.
- External apps: unrestricted deliberate access via a searchable application directory; no forced blocking or hidden dependencies. Optional owner-controlled friction can be considered separately.
- Avoid first-party engagement feeds, autoplay, advertising, streaks, intrusive prompts, mandatory subscriptions, and telemetry without explicit consent.

## Priorities and evidence

P0: compile/install/recovery, stable navigation, permissions, accessibility, backups, accurate availability and a way to reach every installed launchable app.
P1: provider-backed calendars and contacts, configurable home, camera/gallery handoffs, calculator, internationalisation, reliable clock/reminders, native share/capture, essential service selection.
P2: optional local audio and voice notes, widget surface with accessibility exceptions, reader, work profile and private-space support via supported Android APIs, optional household providers.
P3: community-designed standalone tool interfaces, evaluated against security, upkeep, licensing and portability.

Existing market examples: Light Phone optional tools (https://support.thelightphone.com/hc/en-us/articles/360031128671-Tool-Availability-Status); users report calendar, alarms and media gaps (https://www.reddit.com/r/LightPhone/comments/1tbpngw/my_wishlist_after_switching_to_the_light_phone_3/); health/accessibility widget request (https://github.com/MM2-0/Kvaesitso/issues/562); ordinary work and banking needs (https://www.reddit.com/r/dumbphones/comments/1ul2y1o/why_is_the_dumbphone_path_so_hard_is_it/). These are qualitative signals, not representative demand estimates.

## Contribution gate

Describe the everyday activity, why existing Android handoffs are insufficient, expected offline behaviour, permissions, accessibility, failure states, maintenance owner and tests. Discuss substantial features before coding. Respect native safety controls, user autonomy, privacy, compatibility and project licensing. Prefer optional modules and supported Android APIs rather than forks or global hooks.

No feature is considered implemented or supported until corresponding source and validation evidence exist. Keep public documentation free of private personal requirements.
