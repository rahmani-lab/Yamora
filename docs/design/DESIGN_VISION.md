# Yamora — Design Vision

**Version:** 0.1 · **Status:** Direction approved; detailed design proposals pending validation

**Brand:** Yamora (pronounced Ya-mo-ra; always written "Yamora" in Latin script, in every locale) · **Tagline:** Languages and beyond. · **Maintainer / developer:** Rahmani Lab · **Product category:** Personal Learning Platform (primary focus: Language Learning; secondary focus: General Learning)

> Premium by design.
> Free by principle.
> Intelligent by nature.
> Simple by intention.

## 1. Product purpose

**Mission.** Yamora aims to make effective, intelligent, and high-quality learning accessible to everyone, regardless of their financial circumstances. Starting with languages and extending beyond them, Yamora combines evidence-informed learning techniques, thoughtful design, personalized practice, and optional AI assistance in a free and open-source learning platform.

Yamora is an independent, community-oriented, open-source project (MIT license), developed at https://github.com/rahmani-lab/Yamora.

Yamora is a free, offline-first vocabulary learning app intended for Android and iOS, positioned as a personal learning platform with a primary focus on language learning and a secondary focus on general learning. It helps people collect words encountered in real life, understand them in context, review them at suitable intervals, and practice using them. Its goal is useful, sustainable learning, not scientific novelty. Learning science and AI support this goal; neither should add unnecessary complexity.

Core learning must remain useful without a paid subscription, an external AI account or continuous connectivity. Optional AI services may require internet access and a user-provided API key; their availability and possible provider costs must be clearly disclosed.

## 2. Audience and jobs to be done

Design primarily for independent language learners, including students, working adults and readers. Support beginners and experienced learners without assuming technical knowledge or a particular native language.

- Capture a word quickly, including its meaning, pronunciation and context where available.
- Organize and retrieve personal vocabulary with minimal effort.
- Know what to study today and start reviewing immediately.
- Practice weak vocabulary through meaningful exercises.
- Read with minimal interruption and save unfamiliar words.
- Understand progress and decide what to do next.
- Keep control of personal learning data and settings.

## 3. Approved visual direction: Modern Premium

Modern Premium is the primary direction, not a combination of competing visual styles. Yamora should feel refined, calm, trustworthy and contemporary, with restrained moments of delight. It should look like a high-quality consumer product without implying paid access.

| Attribute | Design implication |
|---|---|
| Refined | Consistent spacing, strong typography, deliberate alignment and restrained accents. |
| Minimal | One clear primary action per context; reveal secondary controls when relevant. |
| Warm | Encouraging language, approachable empty states and nonjudgmental feedback. |
| Mature | Avoid childish decoration, excessive badges and noisy game mechanics. |
| Intelligent | Show actionable insights and explain recommendations in plain language. |
| Responsive | Immediate feedback, smooth transitions and predictable navigation. |
| Inclusive | Support multiple scripts, RTL, text scaling, assistive technology and multiple themes. |

Use generous but purposeful whitespace, clear content hierarchy, tonal surfaces, and purposeful motion. Avoid ornamental gradients on every card, excessive rounded boxes, heavy shadows, unnecessary animation and cluttered dashboards. Illustration and playful details are optional, not part of the approved identity yet.

## 4. Experience principles

1. **Learning first:** a useful learning action takes priority over decorative UI.
2. **Fast paths:** frequent tasks such as review, word capture and pronunciation should require as little friction as practical.
3. **Progressive disclosure:** expose advanced controls without burdening everyday use.
4. **Continuity:** keep context, saved data and progress intact across navigation, restarts and upgrades.
5. **Honest intelligence:** distinguish observed results from model estimates; do not imply that AI-generated content is always correct.
6. **Respectful motivation:** celebrate progress without punishment, shame or pressure to maintain streaks.
7. **Offline-first and privacy-conscious:** essential features work locally; disclose online requests, avoid unnecessary data collection, and never expose API keys.
8. **Accessibility by design:** not an optional final enhancement. Include keyboard/screen-reader semantics where relevant, readable contrast and reduced-motion behavior.
9. **Consistent but platform-aware:** share brand and learning concepts across Android and iOS while respecting native navigation and accessibility conventions.
10. **Preserve functionality:** redesign must not silently remove capabilities or change scheduling, review grading, or stored data semantics.

## 5. Experience by surface

| Surface | Desired experience |
|---|---|
| Home | Calm, actionable daily overview; prominent review action and honest progress. |
| Review / flashcards | Distraction-free recall, clear question and answer states, understandable rating choices. |
| Vocabulary / decks | Fast discovery, capture, organization and editing; support hierarchical collections. |
| Smart Practice / writing | Focused tasks, clear instructions, actionable feedback, resilient online/offline states. |
| Reader / reading library | Comfortable long-form typography, easy word lookup, minimal interruption. |
| Statistics | Understandable progress, distinguish observed recall from predicted memory metrics. |
| Settings / backup | Trustworthy, well-organized controls; transparent export/import and destructive-action confirmations. |

These are experience goals rather than finalized screen layouts. The current routes and feature inventory will be checked before screen-level design.

## 6. Success criteria

- A first-time learner can add a word and complete a review without external guidance.
- Returning users can find and start the next learning action quickly.
- Core tasks remain usable with network unavailable and no AI key configured.
- The same semantic actions, states and controls remain recognizable across screens and supported themes.
- Users can comfortably study in RTL and mixed-script content, at larger system text sizes, and with screen-reader support.
- Existing vocabulary, review history, settings and backup capabilities remain intact.
- Beta feedback demonstrates improved clarity and comfort; visual appeal is assessed with real users rather than only internal preferences.

## 7. Decisions and boundaries

**Open-source commitments (principles; not feature claims):** free forever; open source under the MIT license; community-oriented and welcoming to contributors; no mandatory subscriptions or paid feature tiers; no advertisements; no mandatory account for core learning functionality; no sale of user data; offline-first and privacy-first; AI-enhanced, not AI-dependent (optional third-party AI services may require the user's own API key and may incur provider costs); accessible regardless of financial circumstances; professional product quality without commercial paywalls. Where a commitment is not yet reflected in the product, this document treats it as a requirement for future work, not as an existing capability.

**Approved:** free practical product; Modern Premium direction; preserve existing capabilities, palette/surface options, RTL and offline-first design; design documentation before implementation; plan for future iOS.

**Pending:** exact brand colors and default presentation, final typography/font choices, logo refinement, icon style, dimensions, illustration style, motion timings, haptic patterns, navigation changes and screen layouts. Validate with current screenshots, concepts and accessibility checks before adoption.

**Non-goals:** a research-first product; a Duolingo clone; mandatory AI subscriptions; a complete rewrite solely for appearance; an iOS technology decision during visual exploration.

## 8. Source and companion documents

Based on the supplied read-only UI audit of `feat/selective-export-import` (approximate grep counts), and the agreed product and design direction. This document does not certify the current implementation or visual quality. See [Design System](DESIGN_SYSTEM.md) and [UI/UX Roadmap](UI_UX_ROADMAP.md).
