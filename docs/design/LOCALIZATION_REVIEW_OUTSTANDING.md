# Localization reviews outstanding

Strings added by Phase B1 (Home) in all ten locales (`en`, `de`, `es`, `fr`, `tr`, `ja`, `ko`, `zh`, `ar`, `fa`). **All four Persian texts (`home_reading_desc`, `home_practice_desc`, `home_nothing_to_review`, `home_loading`) are approved by the maintainer. Everything else below is a draft that still needs native-speaker review.** This file is the standing record; update it when a review is done.

## 1. Persian descriptions — decided (2026-12-07): keep the shortened texts

| Key | Originally approved (longer) | Shortened in the Phase B1 visual refinement (currently in the app) | English (original → shortened) |
|---|---|---|---|
| `home_reading_desc` (Reading) | `متن بخوانید و واژه‌های جدید را ذخیره کنید` | `خواندن متن و ذخیرهٔ واژه‌ها` | Read texts and save new words → Read and save new words |
| `home_practice_desc` (Smart Practice) | `تمرین‌های متناسب با واژه‌های شما` | `تمرین با واژه‌های شما` | Adaptive drills from your own words → Drills from your own words |

**Decision (maintainer, 2026-12-07): the shortened texts are approved and kept** — Reading: `خواندن متن و ذخیرهٔ واژه‌ها`; Smart Practice: `تمرین با واژه‌های شما`. They are already in `values-fa/strings.xml`, so no code change follows. The originally approved longer texts are kept above for the record only. The Home design is unchanged.

## 2. Draft translations awaiting native review (current text in the app)

| Key | en | de | es | fr | tr | ja | ko | zh | ar |
|---|---|---|---|---|---|---|---|---|---|
| `home_reading_desc` | Read and save new words | Texte lesen, Wörter speichern | Lee y guarda palabras nuevas | Lisez et enregistrez des mots | Okuyun, yeni sözcükleri kaydedin | 読んで新しい単語を保存 | 읽고 새 단어를 저장하세요 | 阅读并保存新单词 | اقرأ واحفظ كلمات جديدة |
| `home_practice_desc` | Drills from your own words | Übungen mit deinen Wörtern | Ejercicios con tus palabras | Exercices avec vos mots | Sözcüklerinizle alıştırma | 自分の単語で練習 | 내 단어로 연습 | 用你的单词练习 | تمارين من كلماتك |
| `home_nothing_to_review` | Nothing to review right now | Gerade gibt es nichts zu wiederholen | No hay nada que repasar ahora | Rien à réviser pour le moment | Şu anda tekrar edilecek bir şey yok | 今は復習するものがありません | 지금은 복습할 카드가 없어요 | 目前没有需要复习的内容 | لا شيء للمراجعة الآن |
| `home_loading` | Loading… | Wird geladen … | Cargando… | Chargement… | Yükleniyor… | 読み込み中… | 로드 중… | 加载中… | جارٍ التحميل… |

Persian (`fa`) for the same keys: `home_reading_desc` = خواندن متن و ذخیرهٔ واژه‌ها; `home_practice_desc` = تمرین با واژه‌های شما; `home_nothing_to_review` = فعلاً کارتی برای مرور ندارید; `home_loading` = در حال بارگذاری…. (All four Persian texts are now approved.)

## 3. Review status

| Locale | Status |
|---|---|
| `fa` | Home: all four strings approved (section 1). Restore strings (section 4): draft. |
| `de` | Draft: native-speaker review outstanding |
| `es` | Draft: native-speaker review outstanding |
| `fr` | Draft: native-speaker review outstanding |
| `tr` | Draft: native-speaker review outstanding |
| `ja` | Draft: native-speaker review outstanding |
| `ko` | Draft: native-speaker review outstanding |
| `zh` | Draft: native-speaker review outstanding |
| `ar` | Draft: native-speaker review outstanding |
| `en` | Source language |

## 4. B2.0.1 restore strings (drafts in every locale except `en`)

Added with the atomic-restore hotfix: the confirmation shown before restoring a backup that contains no learning data.

| Key | en |
|---|---|
| `settings_restore_empty_title` | Empty backup |
| `settings_restore_empty_message` | This backup contains no decks, cards or reading books. Restoring it will permanently delete all your current decks, cards and learning history and leave the app empty. |
| `settings_restore_empty_confirm` | Delete everything and restore |

The other nine locales are in `values-*/strings.xml` and use each locale's existing term for "deck"; all need
native-speaker review (Persian included).

## 5. B2.0.2 concurrent-write safety strings (drafts in every locale except `en`)

| Key | en |
|---|---|
| `stale_write_rejected` | Your data was replaced by a restore, so this change was not saved. The screen now shows the restored data. |
| `data_operation_busy` | Another data operation is still running. Try again when it has finished. |

Any new strings proposed by later phases are listed in their proposal documents and added here once implemented.
