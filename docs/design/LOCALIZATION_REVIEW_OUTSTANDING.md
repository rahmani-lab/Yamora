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

## 4. B2.0.1 restore strings (drafts in every locale except `en`) — Persian awaiting approval

Added with the atomic-restore hotfix: the confirmation shown before restoring a backup that contains no learning data.

| Key | en | fa (draft) |
|---|---|---|
| `settings_restore_empty_title` | Empty backup | پشتیبان خالی |
| `settings_restore_empty_message` | This backup contains no decks, cards or reading books. Restoring it will permanently delete all your current decks, cards and learning history and leave the app empty. | این پشتیبان هیچ دسته، کارت یا کتاب خواندنی ندارد. بازیابی آن همهٔ دسته‌ها، کارت‌ها و سابقهٔ یادگیری فعلی شما را برای همیشه حذف می‌کند و برنامه را خالی می‌گذارد. |
| `settings_restore_empty_confirm` | Delete everything and restore | حذف همه و بازیابی |

The other eight locales are in `values-*/strings.xml` and use each locale's existing term for "deck"; all need
native-speaker review.

## 5. B2.0.2 concurrent-write safety strings (drafts in every locale except `en`)

| Key | en |
|---|---|
| `stale_write_rejected` | Your data was replaced by a restore, so this change was not saved. The screen now shows the restored data. |
| `data_operation_busy` | Another data operation is still running. Try again when it has finished. |

## 6. B2.0.2b recovery-backup strings (drafts in every locale except `en`) — Persian for review

The Recovery backups screen (UI approved on the device on 2026-12-08; the strings below are still drafts), the safety-backup option, Undo and the operation stages (46 keys). Counts are written
as "Label: number" so that no plural forms are needed in any locale. All nine translations are drafts awaiting
native-speaker review; they use each locale's existing terms for "deck", "card", "review" and "backup".

| Key | en | fa (draft) |
|---|---|---|
| `action_undo` | Undo | واگرد |
| `recovery_title` | Recovery backups | پشتیبان‌های بازیابی |
| `recovery_count` | Recovery backups: %1$d | پشتیبان‌های بازیابی: %1$d |
| `recovery_storage_used` | Space used: %1$s | فضای استفاده‌شده: %1$s |
| `recovery_storage_warning` | Recovery backups are using a lot of space (%1$s). Delete the ones you no longer need. | پشتیبان‌های بازیابی فضای زیادی گرفته‌اند (%1$s). آن‌هایی را که دیگر لازم ندارید حذف کنید. |
| `recovery_device_only` | Recovery backups are kept only on this device, inside Yamora. Uninstalling Yamora or clearing its storage deletes them. Use Save a copy… to keep one somewhere else. | پشتیبان‌های بازیابی فقط روی همین دستگاه و درون Yamora نگه داشته می‌شوند. با حذف Yamora یا پاک کردن داده‌های آن، این پشتیبان‌ها هم حذف می‌شوند. برای نگه‌داشتن نسخه‌ای در جای دیگر از «ذخیرهٔ یک نسخه…» استفاده کنید. |
| `recovery_coverage_title` | What a recovery backup contains | پشتیبان بازیابی چه چیزهایی دارد |
| `recovery_coverage` | Included: workspaces, decks, cards, learning progress and review history, tags, linked cards and the reading library. Not included: settings, AI keys, the dictionary cache, card images, downloaded voices and translation models. | شامل: فضاهای کاری، دسته‌ها، کارت‌ها، پیشرفت یادگیری و سابقهٔ مرور، برچسب‌ها، کارت‌های پیوندی و کتابخانهٔ خواندن. شامل نمی‌شود: تنظیمات، کلیدهای هوش مصنوعی، حافظهٔ موقت دیکشنری، تصویرهای کارت، صداها و مدل‌های ترجمهٔ بارگیری‌شده. |
| `recovery_empty` | One is made automatically before you restore or merge a backup, unless you turn it off. | پیش از بازیابی یا ادغام یک پشتیبان، اگر این گزینه را خاموش نکنید، به‌طور خودکار یکی ساخته می‌شود. |
| `recovery_op_before_restore` | Before restore | پیش از بازیابی |
| `recovery_op_before_merge` | Before merge | پیش از ادغام |
| `recovery_op_before_recovery` | Before restoring a recovery backup | پیش از بازیابی یک پشتیبان بازیابی |
| `recovery_contents` | Cards: %1$d · Decks: %2$d · Reviews: %3$d | %1$d کارت · %2$d دسته · %3$d مرور |
| `recovery_contents_unknown` | Contents not available | محتوا در دسترس نیست |
| `recovery_action_restore` | Restore | بازیابی |
| `recovery_action_save_copy` | Save a copy… | ذخیرهٔ یک نسخه… |
| `recovery_action_delete` | Delete | حذف |
| `recovery_delete_title` | Delete this recovery backup? | این پشتیبان بازیابی حذف شود؟ |
| `recovery_delete_message` | The recovery backup from %1$s (%2$s) will be removed from this device permanently. Your current data is not affected. | پشتیبان بازیابیِ %1$s (%2$s) برای همیشه از این دستگاه حذف می‌شود. داده‌های فعلی شما تغییری نمی‌کند. |
| `recovery_deleted` | Recovery backup deleted. | پشتیبان بازیابی حذف شد. |
| `recovery_delete_failed` | The recovery backup could not be deleted. | پشتیبان بازیابی حذف نشد. |
| `recovery_copy_saved` | Copy saved. | نسخه ذخیره شد. |
| `recovery_copy_failed` | The copy could not be saved. | نسخه ذخیره نشد. |
| `recovery_restore_title` | Restore this recovery backup? | این پشتیبان بازیابی بازگردانده شود؟ |
| `recovery_restore_message` | Your current data will be replaced by the data saved on %1$s. | داده‌های فعلی شما با داده‌های ذخیره‌شده در %1$s جایگزین می‌شود. |
| `recovery_undo_title` | Undo? | واگرد شود؟ |
| `recovery_undo_message` | Your data will go back to how it was on %1$s. | داده‌های شما به وضعیتِ %1$s برمی‌گردد. |
| `recovery_reviews_since` | Reviews recorded since then: %1$d | مرورهای ثبت‌شده از آن زمان: %1$d |
| `safety_option` | Back up current data first | ابتدا از داده‌های فعلی پشتیبان بگیر |
| `safety_off_warning` | Without a recovery backup, your current data cannot be brought back if this turns out to be the wrong file. | بدون پشتیبان بازیابی، اگر فایل اشتباهی انتخاب شده باشد، داده‌های فعلی شما قابل بازگرداندن نیست. |
| `restore_contains` | In this backup — Cards: %1$d · Decks: %2$d · Reviews: %3$d | این پشتیبان %1$d کارت، %2$d دسته و %3$d مرور دارد. |
| `progress_checking` | Checking the file… | در حال بررسی فایل… |
| `progress_saving` | Saving a recovery backup of your current data… | در حال ذخیرهٔ پشتیبان بازیابی از داده‌های فعلی… |
| `progress_replacing` | Replacing your data… | در حال جایگزینی داده‌ها… |
| `progress_merging` | Adding the backup’s data… | در حال افزودن داده‌های پشتیبان… |
| `progress_finishing` | Finishing… | در حال پایان دادن… |
| `progress_no_cancel` | This step can’t be cancelled. If anything fails, your data stays as it was. | این مرحله قابل لغو نیست. اگر مشکلی پیش بیاید، داده‌های شما دست‌نخورده می‌ماند. |
| `operation_cancelled` | Cancelled. Your data was not changed. | لغو شد. داده‌های شما تغییری نکرد. |
| `operation_completed_before_cancel` | The restore had already finished when it was cancelled. | بازیابی پیش از لغو به پایان رسیده بود. |
| `recovery_empty_title` | No recovery backups yet | هنوز پشتیبان بازیابی‌ای نیست |
| `recovery_storage_free` | Free space on this device: %1$s | فضای آزاد این دستگاه: %1$s |
| `recovery_coverage_summary` | Your learning data only — not settings, AI keys or downloaded files. | فقط داده‌های یادگیری شما؛ نه تنظیمات، کلیدهای هوش مصنوعی یا فایل‌های بارگیری‌شده. |
| `recovery_show_details` | Show details | نمایش جزئیات |
| `recovery_hide_details` | Hide details | پنهان کردن جزئیات |
| `recovery_more_options` | More options for the recovery backup from %1$s | گزینه‌های بیشتر برای پشتیبان بازیابیِ %1$s |
| `recovery_replaces_all` | All learning data changed since then will be replaced: cards and decks added, edited or deleted, learning progress, review history and the reading library. | همهٔ داده‌های یادگیری که از آن زمان تغییر کرده‌اند جایگزین می‌شوند: کارت‌ها و دسته‌های افزوده، ویرایش یا حذف‌شده، پیشرفت یادگیری، سابقهٔ مرور و کتابخانهٔ خواندن. |

Any new strings proposed by later phases are listed in their proposal documents and added here once implemented.

## 7. B2.2c deck-deletion safeguard strings (drafts in every locale except `en`) — Persian for review

The Decks screen's delete dialogs now state when an option is not available and why (B2.2c,
`docs/engineering/HIERARCHY_REPOSITORY_OPERATIONS.md` §5.4). There are 5 keys. All nine translations are drafts
awaiting native-speaker review; they use each locale's existing terms for "deck", "lesson" and "card".
**B2.5:** `deck_delete_blocked_hidden` and the "keep" strings of the interim dialog are removed (section 11): every level
can now be deleted, with explicit choices.

| Key | en | fa (draft) |
|---|---|---|
| `deck_operation_changed` | The decks changed in the meantime, so nothing was done. Check them and try again. | دسته‌ها در این فاصله تغییر کردند، پس کاری انجام نشد. آن‌ها را بررسی کنید و دوباره امتحان کنید. |
| `deck_delete_blocked_title` | Can’t delete this here yet | فعلاً از اینجا حذف نمی‌شود |
| `deck_delete_blocked_hidden` | “%1$s” contains sub-decks that this screen can’t show yet. To keep them safe, it can’t be deleted here for now. | «%1$s» زیردسته‌هایی دارد که این صفحه هنوز نمی‌تواند نشان دهد. برای حفظ آن‌ها، فعلاً از اینجا حذف نمی‌شود. |
| `deck_delete_blocked_links` | “%1$s” is still linked to other decks by data from an older version. It can’t be deleted until that is repaired. Nothing was changed. | «%1$s» هنوز با داده‌هایی از نسخه‌ای قدیمی‌تر به دسته‌های دیگر پیوند دارد. تا وقتی این مشکل ترمیم نشود، حذف نمی‌شود. چیزی تغییر نکرد. |
| `deck_delete_keep_unavailable_cards` | Keeping the lessons isn’t available here: “%1$s” has %2$d card(s) of its own, and this screen can’t yet ask where they should go. Move them to another deck first. | نگه داشتن درس‌ها اینجا ممکن نیست: «%1$s» %2$d کارت مخصوص خودش دارد و این صفحه هنوز نمی‌تواند بپرسد این کارت‌ها به کجا بروند. ابتدا آن‌ها را به دستهٔ دیگری منتقل کنید. |

## 8. B2.4b recursive Decks screen strings (drafts in every locale except `en`) — Persian for review

B2.4b (PR #66) replaces the book / lesson wording with **Deck / Sub-deck** (R4) and adds the overview, indicator and
accessibility texts of `B2.4_RECURSIVE_DECKS_PROPOSAL.md`. The two indicator texts were approved by the owner
(2026-12-12): «در مرور روزانه نیست» and «بخشی در مرور روزانه است». Everything else is a draft in every locale except
`en`, using each locale's existing word for "deck" (fa دسته / زیردسته, de Stapel / Unterstapel, es mazo / submazo,
fr paquet / sous-paquet, tr deste / alt deste, ja デッキ / サブデッキ, ko 덱 / 하위 덱, zh 卡组 / 子卡组, ar مجموعة /
مجموعة فرعية). `deck_number` (`%d`) is not translatable: it only localizes digits.

**Removed** (book / lesson wording): `deck_add_lesson`, `deck_new_lesson`, `deck_lessons_count`, `deck_study_all`,
`deck_delete_book_title`, `deck_delete_book_message`, `deck_delete_keep`, `deck_delete_keep_unavailable_cards`.
`deck_delete_blocked_hidden` is reworded (the screen now shows sub-decks; deep deletion is what is not available yet).

**Separator:** `deck_meta_separator` joins the parts of the row meta line and the overview lines. It is " · " everywhere
except Persian and Arabic, which use the comma "، ". On the API 36 screenshots a middle dot beside Persian digits read as
a zero: «در روز ۲ · دسته» looked like «۲۰».

| Key | en | fa (draft unless noted) |
|---|---|---|
| `deck_delete_blocked_hidden` | “%1$s” has sub-decks further down. Deleting a tree that deep isn’t available yet, so to keep them safe it can’t be deleted here for now. | «%1$s» در سطح‌های پایین‌تر هم زیردسته دارد. حذف چنین درختی هنوز ممکن نیست؛ برای حفظ آن‌ها، فعلاً از اینجا حذف نمی‌شود. |
| `deck_add_sub_deck` | Add sub-deck | افزودن زیردسته |
| `deck_new_sub_deck` | New sub-deck | زیردستهٔ جدید |
| `deck_delete_with_sub_decks_title` | Delete deck and sub-decks? | دسته و زیردسته‌ها حذف شوند؟ |
| `deck_delete_with_sub_decks_message` | “%1$s” has %2$d sub-deck(s). Delete them and their cards too, or keep the sub-decks as separate decks? | «%1$s» %2$d زیردسته دارد. آن‌ها و کارت‌هایشان هم حذف شوند، یا زیردسته‌ها به‌صورت دسته‌های جداگانه نگه داشته شوند؟ |
| `deck_delete_keep_sub_decks` | Keep sub-decks | نگه داشتن زیردسته‌ها |
| `deck_delete_keep_sub_decks_unavailable_cards` | Keeping the sub-decks isn’t available here: “%1$s” has %2$d card(s) of its own, and this screen can’t yet ask where they should go. Move them to another deck first. | نگه داشتن زیردسته‌ها اینجا ممکن نیست: «%1$s» %2$d کارت مخصوص خودش دارد و این صفحه هنوز نمی‌تواند بپرسد آن‌ها به کجا بروند. ابتدا آن‌ها را به دستهٔ دیگری منتقل کنید. |
| `decks_expand_all` | Expand all | باز کردن همه |
| `decks_collapse_all` | Collapse all | بستن همه |
| `decks_overview_totals` | %1$s (%2$s) · %3$s | %1$s (%2$s)، %3$s |
| `decks_today_review` | Today’s review | مرور امروز |
| `decks_new_card_limit` | New-card limit %d a day | سقف کارت جدید: %d در روز |
| `decks_secondary_line` | %1$s · %2$s | %1$s، %2$s |
| `deck_not_in_daily_review` | Not in daily review | در مرور روزانه نیست |
| `deck_partly_in_daily_review` | Partly in daily review | بخشی در مرور روزانه است |
| `deck_no_cards_yet` | No cards yet | هنوز کارتی ندارد |
| `deck_all_learned` | all learned | همه آموخته |
| `deck_a11y_level` | level %d | سطح %d |
| `deck_study_a11y` | Study %1$s | مطالعهٔ %1$s |
| `deck_study_a11y_unavailable` | %1$s: nothing to study now | %1$s: فعلاً چیزی برای مطالعه نیست |
| `deck_more_a11y` | More options for %1$s | گزینه‌های بیشتر برای %1$s |
| ~~`deck_action_expand`~~ | Expand | باز کردن (removed in B2.4c: `deck_action_expand_named`) |
| ~~`deck_action_collapse`~~ | Collapse | بستن (removed in B2.4c: `deck_action_collapse_named`) |
| `deck_action_open_cards` | Open cards | نمایش کارت‌ها |
| `deck_state_expanded` | Expanded | باز |
| `deck_state_collapsed` | Collapsed | بسته |
| `deck_state_deeper` | Has deeper sub-decks | زیردسته‌های عمیق‌تری دارد (B2.4c wording) |
| `deck_open_own_cards` | Cards in this deck | کارت‌های همین دسته |
| `decks_count` | one: %d deck / other: %d decks | %d دسته |
| `decks_top_level_count` | %d top-level | %d دستهٔ اصلی |
| `deck_cards_count` | one: %d card / other: %d cards | %d کارت |
| `decks_not_in_daily_review_count` | one: %d deck not in daily review / other: %d decks not in daily review | %d دسته در مرور روزانه نیست |
| `deck_a11y_cards_in_this_deck` | one: %d card in this deck / other: %d cards in this deck | %d کارت در همین دسته |
| `deck_a11y_sub_decks` | one: %d sub-deck / other: %d sub-decks | %d زیردسته |
| `deck_a11y_cards_in_total` | one: %d card in total / other: %d cards in total | در مجموع %d کارت |
| `deck_study_a11y_subtree` | one: Study %1$s and its %2$d sub-deck / other: Study %1$s and its %2$d sub-decks | مطالعهٔ %1$s و %2$d زیردستهٔ آن |

## 9. B2.4c focused deck view strings (drafts in every locale except `en`) — Persian for review

Added in every locale. `deck_deeper_not_shown` ("not shown yet", B2.4b) is removed: deeper sub-decks are now reachable.

| Key | en | fa (draft) |
|---|---|---|
| `deck_action_open_deck` | Open deck | باز کردن دسته |
| `deck_action_expand_named` | Expand %1$s | باز کردن %1$s |
| `deck_action_collapse_named` | Collapse %1$s | بستن %1$s |
| `deck_focus_up` | Up one level | یک سطح بالاتر |
| `deck_focus_sub_decks` | Sub-decks | زیردسته‌ها |
| `deck_focus_no_sub_decks` | No sub-decks | زیردسته‌ای ندارد |
| `deck_breadcrumb_list` | Back to all decks | بازگشت به همهٔ دسته‌ها |
| `deck_breadcrumb_go` | Go to %1$s, level %2$d | رفتن به %1$s، سطح %2$d |
| `deck_breadcrumb_hidden` | one: Show %d hidden level / other: Show %d hidden levels | نمایش %d سطح پنهان |
| `deck_route_rejected` | This deck is no longer available. | این دسته دیگر در دسترس نیست. |
| `deck_action_open_named` | Open %1$s (TalkBack label of the drill-in chevron, B2.4c-UX-01) | باز کردن دستهٔ %1$s |

## 10. B2.4d deck search strings (drafts in every locale except `en`) — Persian for review

| Key | en | fa (draft) |
|---|---|---|
| `decks_search` | Search decks | جست‌وجوی دسته‌ها |
| `decks_search_clear` | Clear search | پاک کردن جست‌وجو |
| `decks_search_close` | Close search | بستن جست‌وجو |
| `decks_search_hint` | Type part of a deck name or its path | بخشی از نام دسته یا مسیر آن را بنویسید |
| `decks_search_none` | No decks match “%1$s” | هیچ دسته‌ای با «%1$s» مطابقت ندارد |
| `decks_search_show_more` | Show more | نمایش بیشتر |
| `decks_search_count` | one: %d deck found / other: %d decks found | %d دسته پیدا شد |
| `deck_search_ordinal` | %1$d of %2$d | %1$d از %2$d |
| `deck_search_path` | Path: %1$s | مسیر: %1$s |
| `deck_search_full_path` | Full path | مسیر کامل |

The search normalization (Arabic/Persian letter forms, the zero-width non-joiner, diacritics) also awaits the
localization review (design §11).

## 11. B2.5 deck management strings (drafts in every locale except `en`) — Persian for review

Move to…, the destination picker, the delete dialog's explicit choices (R3) and the sibling-name warning
(`docs/engineering/B2.5_HIERARCHY_MANAGEMENT.md`). There are 41 keys (40 strings, 1 plural). All nine translations are
drafts awaiting native-speaker review; they use each locale's existing terms for "deck", "sub-deck" and "card" (fa:
دسته، زیردسته، کارت). Six B2.2c keys that no screen uses any more were removed from every locale:
`deck_delete_blocked_hidden`, `deck_delete_keep_sub_decks_unavailable_cards`, `deck_delete_with_sub_decks_title`,
`deck_delete_with_sub_decks_message`, `deck_delete_keep_sub_decks`, `deck_delete_all`.

| Key | en | fa (draft) |
|---|---|---|
| `deck_move_to` | Move to… | انتقال به… |
| `deck_move_picker_title` | Move “%1$s” to… | انتقال «%1$s» به… |
| `deck_picker_top_level` | Top level | سطح اصلی |
| `deck_picker_current_place` | Now in: %1$s | اکنون در: %1$s |
| `deck_picker_search` | Search decks | جست‌وجوی دسته‌ها |
| `deck_picker_none` | No matching deck can be chosen here. | دسته‌ای که بتوان اینجا انتخاب کرد پیدا نشد. |
| `deck_picker_no_destinations` | There is no other deck to choose. | دستهٔ دیگری برای انتخاب وجود ندارد. |
| `deck_move_title` | Move deck? | دسته منتقل شود؟ |
| `deck_move_to_top_level_message` | “%1$s” will become a top-level deck. | «%1$s» به یک دستهٔ اصلی تبدیل می‌شود. |
| `deck_move_to_deck_message` | “%1$s” will be moved into %2$s. | «%1$s» به داخل %2$s منتقل می‌شود. |
| `deck_move_keeps` | Everything inside moves with it: %1$s and %2$s. Learning progress, schedules and review history are kept. | هرچه درون آن است همراهش منتقل می‌شود: %1$s و %2$s. پیشرفت یادگیری، زمان‌بندی‌ها و سابقهٔ مرور حفظ می‌شوند. |
| `deck_name_taken_there` | A deck named “%1$s” is already there. Both will be kept. | دسته‌ای با نام «%1$s» از قبل آنجا هست. هر دو نگه داشته می‌شوند. |
| `deck_move_confirm` | Move | انتقال |
| `deck_moved` | “%1$s” was moved. | «%1$s» منتقل شد. |
| `deck_move_unchanged` | “%1$s” is already there. | «%1$s» همین حالا آنجاست. |
| `deck_name_taken_warning` | A deck with this name is already here. Both will be kept. | دسته‌ای با همین نام اینجا هست. هر دو نگه داشته می‌شوند. |
| `deck_delete_choose_title` | Delete “%1$s”? | «%1$s» حذف شود؟ |
| `deck_delete_contains` | “%1$s” contains %2$s with %3$s. | «%1$s» شامل %2$s با %3$s است. |
| `deck_delete_contains_own` | It also has %1$s of its own. | خودش هم %1$s دارد. |
| `deck_delete_children_heading` | What happens to its sub-decks? | زیردسته‌هایش چه شوند؟ |
| `deck_delete_children_to_parent` | Move them to “%1$s” | انتقال به «%1$s» |
| `deck_delete_children_to_top_level` | Make them top-level decks | تبدیل به دسته‌های اصلی |
| `deck_delete_children_to_deck` | Move them to another deck… | انتقال به دستهٔ دیگری… |
| `deck_delete_children_to_deck_chosen` | Move them to %1$s | انتقال به %1$s |
| `deck_delete_children_delete` | Delete them too, with their %1$s | آن‌ها هم همراه با %1$s حذف شوند |
| `deck_delete_children_keep_note` | Each sub-deck is kept whole: its own sub-decks, cards and learning progress stay with it. | هر زیردسته کامل نگه داشته می‌شود: زیردسته‌ها، کارت‌ها و پیشرفت یادگیری‌اش همراهش می‌مانند. |
| `deck_delete_cards_heading` | What happens to the %2$s in “%1$s” itself? | %2$s خودِ «%1$s» چه شوند؟ |
| `deck_delete_cards_to_deck` | Move them to another deck… | انتقال به دستهٔ دیگری… |
| `deck_delete_cards_to_deck_chosen` | Move them to %1$s | انتقال به %1$s |
| `deck_delete_cards_delete` | Delete the %1$s, with their learning history | حذف %1$s همراه با سابقهٔ یادگیری‌شان |
| `deck_delete_children_destination_invalid` | That deck can no longer take the sub-decks. Choose another place. | آن دسته دیگر نمی‌تواند زیردسته‌ها را بپذیرد. جای دیگری انتخاب کنید. |
| `deck_delete_cards_destination_invalid` | That deck can no longer take the cards. Choose another deck. | آن دسته دیگر نمی‌تواند کارت‌ها را بپذیرد. دستهٔ دیگری انتخاب کنید. |
| `deck_delete_summary_all` | Will be permanently deleted: %1$s and %2$s. | برای همیشه حذف می‌شود: %1$s و %2$s. |
| `deck_delete_summary_keep` | Only “%1$s” will be deleted; %2$s will be kept. | فقط «%1$s» حذف می‌شود؛ %2$s نگه داشته می‌شوند. |
| `deck_delete_summary_cards_moved` | %1$s will be moved. | %1$s منتقل می‌شوند. |
| `deck_delete_summary_cards_deleted` | %1$s will be permanently deleted. | %1$s برای همیشه حذف می‌شوند. |
| `deck_delete_name_conflicts` | Decks with these names are already there: %1$s. All of them are kept. | دسته‌هایی با همین نام از قبل آنجا هستند: %1$s. همه نگه داشته می‌شوند. |
| `deck_list_separator` | “, ” (between names in a list) | «، » |
| `deck_delete_pick_children_title` | Move the sub-decks to… | انتقال زیردسته‌ها به… |
| `deck_delete_pick_cards_title` | Move the cards to… | انتقال کارت‌ها به… |
| `deck_summary_decks` (plurals) | one: %d deck / other: %d decks | %d دسته |

## 12. B2.6 (M1) backup, import and merge strings (drafts in every locale except `en`) — Persian for review

The Backup & Restore screen, the merge and import previews and their questions, the structured results (restore,
merge, import, refusals, stale and busy states, recovery-backup failures), the completion summary and the migration
repair summary (`docs/engineering/B2.6_HIERARCHICAL_BACKUP.md`). There are 131 new keys (114 strings, 17 plurals) and one
changed string. All nine translations are drafts awaiting native-speaker review. Plurals have every quantity each
language needs (Arabic: six; Japanese, Korean and Chinese: one), checked by `LocalizationCompletenessTest`. They use each
locale's existing terms for "deck", "sub-deck", "card", "workspace", "backup" and "recovery backup" (fa: دسته، زیردسته،
کارت، فضای کاری، پشتیبان، پشتیبان بازیابی). Three keys that no screen uses any more were removed from every locale:
`import_confirm`, `import_done`, `settings_restore_backup`. Plurals are shown by their `other` form.

| Key | en | fa (draft) |
|---|---|---|
| `recovery_op_before_import` | Before import | پیش از وارد کردن |
| `progress_importing` | Adding the cards… | در حال افزودن کارت‌ها… |
| `transfer_not_changed` | Your current data was not changed. | داده‌های فعلی شما تغییری نکرد. |
| `transfer_technical` | Technical detail: %1$s | جزئیات فنی: %1$s |
| `transfer_failed_restore` | The restore failed. | بازیابی ناموفق بود. |
| `transfer_failed_merge` | The merge failed. Nothing was added. | ادغام ناموفق بود. چیزی اضافه نشد. |
| `transfer_failed_recovery` | The recovery backup could not be restored. | پشتیبان بازیابی بازگردانده نشد. |
| `transfer_failed_import` | The import failed. Nothing was added. | ورود ناموفق بود. چیزی اضافه نشد. |
| `transfer_problem_not_backup` | This file is not a Yamora full backup. | این فایل پشتیبان کامل Yamora نیست. |
| `transfer_problem_selective` | This file is a selective export, not a full backup: use Import a selection. | این فایل خروجی انتخابی است، نه پشتیبان کامل: از «ورود موارد انتخابی» استفاده کنید. |
| `transfer_problem_card_export` | This file is a card export, not a full backup: use Import cards. | این فایل خروجی کارت است، نه پشتیبان کامل: از «ورود کارت‌ها» استفاده کنید. |
| `transfer_problem_newer` | This backup was made by a newer version of Yamora (format %1$d). Update the app to use it. | این پشتیبان با نسخهٔ جدیدتری از Yamora ساخته شده است (قالب %1$d). برای استفاده، برنامه را به‌روز کنید. |
| `transfer_problem_unknown_format` | This file is not a Yamora full backup (unknown format %1$d). | این فایل پشتیبان کامل Yamora نیست (قالب ناشناختهٔ %1$d). |
| `transfer_problem_damaged` | The file is damaged and cannot be read. | فایل آسیب دیده است و خوانده نمی‌شود. |
| `transfer_problem_legacy_two` | The card “%1$s” has two different meanings (in “meaning” and in the older “persianMeaning”). Keep one of them in the file and try again. | کارت «%1$s» دو معنای متفاوت دارد (در «meaning» و در «persianMeaning» قدیمی‌تر). فقط یکی را در فایل نگه دارید و دوباره تلاش کنید. |
| `transfer_problem_legacy_two_at` | The card “%1$s” (card %2$d in the file) has two different meanings (in “meaning” and in the older “persianMeaning”). Keep one of them in the file and try again. | کارت «%1$s» (کارت %2$d در فایل) دو معنای متفاوت دارد (در «meaning» و در «persianMeaning» قدیمی‌تر). فقط یکی را در فایل نگه دارید و دوباره تلاش کنید. |
| `transfer_problem_legacy_not_text` | The card “%1$s” has a “%2$s” that is not text. | «%2$s» در کارت «%1$s» متن نیست. |
| `transfer_problem_repeated` | This backup is damaged: some records would silently replace others, so nothing can be restored or merged from it. Use another backup. | این پشتیبان آسیب دیده است: برخی رکوردها بی‌صدا جای رکوردهای دیگر را می‌گیرند، پس نمی‌توان چیزی از آن بازیابی یا ادغام کرد. از پشتیبان دیگری استفاده کنید. |
| `transfer_problem_item` | %1$s: %2$d (%3$s) | %1$s: %2$d (%3$s) |
| `transfer_problem_count` | %1$s: %2$d | %1$s: %2$d |
| `transfer_identity_workspace_id` | Repeated workspace ids | شناسه‌های تکراری فضای کاری |
| `transfer_identity_workspace_languages` | Workspaces with the same languages and name | فضاهای کاری با زبان‌ها و نام یکسان |
| `transfer_identity_deck_id` | Repeated deck ids | شناسه‌های تکراری دسته |
| `transfer_identity_card_id` | Repeated card ids | شناسه‌های تکراری کارت |
| `transfer_identity_card_schedule` | Cards with more than one schedule | کارت‌هایی با بیش از یک زمان‌بندی |
| `transfer_identity_tag_id` | Repeated tag ids | شناسه‌های تکراری برچسب |
| `transfer_identity_tag_name` | Tag names used by more than one tag | نام‌های برچسبی که چند برچسب از آن استفاده می‌کنند |
| `transfer_identity_tag_link` | Repeated tag links | پیوندهای تکراری برچسب |
| `transfer_identity_card_link` | Repeated card links | پیوندهای تکراری کارت |
| `transfer_identity_review_log_id` | Repeated review record ids | شناسه‌های تکراری سابقهٔ مرور |
| `transfer_identity_book_id` | Repeated reading book ids | شناسه‌های تکراری کتاب مطالعه |
| `transfer_identity_chapter_id` | Repeated chapter ids | شناسه‌های تکراری فصل |
| `transfer_problem_missing_refs` | This backup can't be restored: some records refer to records it does not contain. | این پشتیبان بازیابی نمی‌شود: برخی رکوردها به رکوردهایی اشاره می‌کنند که در آن نیستند. |
| `transfer_problem_zero_refs` | This backup can't be merged: some records refer to the id 0, which identifies no record. | این پشتیبان ادغام نمی‌شود: برخی رکوردها به شناسهٔ ۰ اشاره می‌کنند که هیچ رکوردی را مشخص نمی‌کند. |
| `transfer_ref_card_deck` | Cards whose deck is missing | کارت‌هایی که دسته‌شان وجود ندارد |
| `transfer_ref_schedule_card` | Schedules whose card is missing | زمان‌بندی‌هایی که کارتشان وجود ندارد |
| `transfer_ref_review_card` | Review records whose card is missing | سابقه‌های مروری که کارتشان وجود ندارد |
| `transfer_ref_tag_link` | Tag links whose card or tag is missing | پیوندهای برچسبی که کارت یا برچسبشان وجود ندارد |
| `transfer_ref_card_link` | Card links whose card is missing | پیوندهای کارتی که کارتشان وجود ندارد |
| `transfer_ref_chapter_book` | Chapters whose book is missing | فصل‌هایی که کتابشان وجود ندارد |
| `transfer_problem_too_large` | This file is too large to import on this device (%1$s; the limit is %2$s). | این فایل برای ورود در این دستگاه بیش از حد بزرگ است (%1$s؛ حداکثر %2$s). |
| `transfer_problem_not_card_file` | This file is not a card file Yamora can read (JSON, CSV or Anki text). | این فایل، فایل کارتی نیست که Yamora بتواند بخواند (JSON، CSV یا متن Anki). |
| `transfer_problem_unreadable` | The file could not be read. | فایل خوانده نشد. |
| `transfer_empty_backup` | This backup contains no decks, cards or reading books. Restoring it would delete all your current data. | این پشتیبان هیچ دسته، کارت یا کتاب مطالعه‌ای ندارد. بازیابی آن همهٔ داده‌های فعلی شما را حذف می‌کند. |
| `transfer_recovery_unavailable` | Recovery backups are not available on this device, so nothing was done. | پشتیبان‌های بازیابی در این دستگاه در دسترس نیستند، پس کاری انجام نشد. |
| `transfer_recovery_failed` | The recovery backup could not be saved, so nothing was done. | پشتیبان بازیابی ذخیره نشد، پس کاری انجام نشد. |
| `transfer_recovery_reason_space` | There is not enough free space on this device. | فضای خالی کافی در این دستگاه نیست. |
| `transfer_recovery_reason_write` | It could not be written. | نوشته نشد. |
| `transfer_recovery_reason_verify` | It could not be verified after writing. | پس از نوشتن، بررسی نشد. |
| `transfer_recovery_reason_publish` | It could not be stored. | نگه‌داری نشد. |
| `transfer_recovery_damaged` | This recovery backup is damaged or incomplete (its checksum does not match). | این پشتیبان بازیابی آسیب دیده یا ناقص است (مجموع بررسی آن مطابقت ندارد). |
| `transfer_settings_unavailable` | The restore did not run: the app's settings could not be saved. | بازیابی انجام نشد: تنظیمات برنامه ذخیره نشد. |
| `transfer_stale` | Your data or the file changed after the preview, so nothing was done. Open the file again to see a new preview. | داده‌های شما یا فایل پس از پیش‌نمایش تغییر کرد، پس کاری انجام نشد. برای پیش‌نمایش تازه، فایل را دوباره باز کنید. |
| `transfer_unresolved` | Some choices in the preview are still open. | هنوز برخی انتخاب‌های پیش‌نمایش انجام نشده است. |
| `transfer_restored_choose_workspace` | Choose the restored workspace in Settings. | فضای کاری بازیابی‌شده را در تنظیمات انتخاب کنید. |
| `transfer_restored_also` | Also restored: %1$s. | همچنین بازیابی شد: %1$s. |
| `transfer_summary_merged` | Merged: %1$s. | ادغام شد: %1$s. |
| `transfer_summary_imported` | Imported: %1$s. | وارد شد: %1$s. |
| `transfer_nothing_added` | Nothing was added: everything in the file is already here. | چیزی اضافه نشد: همهٔ محتوای فایل از قبل اینجاست. |
| `transfer_list_separator` | ,  | ،  |
| `transfer_preview_merge_title` | Merge this backup? | این پشتیبان ادغام شود؟ |
| `transfer_preview_import_title` | Import these cards? | این کارت‌ها وارد شوند؟ |
| `transfer_preview_selection_title` | Import this selection? | این موارد انتخابی وارد شوند؟ |
| `transfer_preview_nothing_changes` | Nothing you have now is changed or deleted. Cards already here stay exactly as they are; the file's copies of them are not added. | هیچ‌چیز از آنچه اکنون دارید تغییر نمی‌کند یا حذف نمی‌شود. کارت‌هایی که از قبل هستند همان‌طور می‌مانند و نسخهٔ آن‌ها در فایل اضافه نمی‌شود. |
| `transfer_preview_adds` | This adds: | این موارد اضافه می‌شود: |
| `transfer_preview_into` | Into: %1$s | به: %1$s |
| `transfer_preview_new_workspace` | New workspace: %1$s | فضای کاری تازه: %1$s |
| `transfer_preview_choices` | Choose where these go: | جای این موارد را انتخاب کنید: |
| `transfer_preview_depth` | Some decks will be more than %1$d levels deep. | برخی دسته‌ها بیش از %1$d سطح عمق خواهند داشت. |
| `transfer_q_workspace` | Workspace “%1$s” from the file | فضای کاری «%1$s» از فایل |
| `transfer_q_workspace_none` | No workspace here matches it. | هیچ فضای کاری اینجا با آن مطابقت ندارد. |
| `transfer_q_workspace_several` | More than one workspace here matches it. | بیش از یک فضای کاری اینجا با آن مطابقت دارد. |
| `transfer_q_workspace_new` | A new workspace | یک فضای کاری تازه |
| `transfer_q_deck` | “%1$s” matches more than one deck in %2$s. | «%1$s» با بیش از یک دسته در %2$s مطابقت دارد. |
| `transfer_q_deck_into` | Into %1$s | در %1$s |
| `transfer_q_deck_separate` | As a separate new deck | به‌صورت یک دستهٔ تازهٔ جداگانه |
| `transfer_preview_continue` | Continue | ادامه |
| `transfer_preview_import` | Import | وارد کردن |
| `transfer_workspace_languages` | %1$s → %2$s | %1$s ← %2$s |
| `transfer_workspace_named` | %1$s · %2$s | %1$s · %2$s |
| `transfer_workspace_untitled` | Untitled workspace | فضای کاری بی‌نام |
| `backup_title` | Backup & restore | پشتیبان‌گیری و بازیابی |
| `backup_open` | Backup & restore | پشتیبان‌گیری و بازیابی |
| `backup_open_desc` | Back up, restore, merge, import and export your learning data. | پشتیبان‌گیری، بازیابی، ادغام، ورود و خروج داده‌های یادگیری. |
| `backup_full_desc` | A full backup holds everything: workspaces, decks, cards, learning progress, review history and the reading library. | پشتیبان کامل همه‌چیز را دارد: فضاهای کاری، دسته‌ها، کارت‌ها، پیشرفت یادگیری، سابقهٔ مرور و کتابخانهٔ مطالعه. |
| `backup_restore_or_merge` | Restore or merge a backup… | بازیابی یا ادغام پشتیبان… |
| `backup_cards_desc` | Card files hold cards with their deck paths, without learning progress. | فایل‌های کارت، کارت‌ها را با مسیر دسته‌شان و بدون پیشرفت یادگیری دارند. |
| `backup_selection_desc` | Export or import chosen decks and reading books. | دسته‌ها و کتاب‌های مطالعهٔ انتخابی را خروجی یا ورودی بگیرید. |
| `backup_last_title` | Last operation | آخرین عملیات |
| `backup_last_finished` | Finished %1$s | پایان: %1$s |
| `backup_last_undo_available` | Undo is available: a recovery backup was made just before. | قابل واگرد است: درست پیش از آن یک پشتیبان بازیابی ساخته شد. |
| `backup_last_undo_gone` | The recovery backup made just before it is no longer on this device. | پشتیبان بازیابیِ پیش از آن دیگر در این دستگاه نیست. |
| `backup_last_no_recovery` | No recovery backup was made before it. | پیش از آن پشتیبان بازیابی ساخته نشد. |
| `backup_dismiss` | Dismiss | بستن |
| `backup_op_restore` | Restore | بازیابی |
| `backup_op_merge` | Merge | ادغام |
| `backup_op_recovery` | Recovery backup restored | پشتیبان بازیابی بازگردانده شد |
| `backup_op_import_cards` | Card import | ورود کارت‌ها |
| `backup_op_import_selection` | Selection import | ورود انتخابی |
| `backup_repair_title` | Repairs after the update | ترمیم‌های پس از به‌روزرسانی |
| `backup_repair_missing` | Pointed to a deck that no longer exists | به دسته‌ای اشاره می‌کرد که دیگر وجود ندارد |
| `backup_repair_self` | Was its own parent | والد خودش بود |
| `backup_repair_cycle` | Was in a loop with other decks | با دسته‌های دیگر در یک حلقه بود |
| `backup_repair_workspace` | Was linked to a deck in another workspace | به دسته‌ای در فضای کاری دیگر پیوند داشت |
| `backup_repair_moved` | These decks are now top-level decks: %1$s | این دسته‌ها اکنون در سطح بالا هستند: %1$s |
| `backup_repair_kept` | Your cards, learning progress, review history, tags and links were kept: the update checked them before it finished. | کارت‌ها، پیشرفت یادگیری، سابقهٔ مرور، برچسب‌ها و پیوندهای شما حفظ شد: به‌روزرسانی پیش از پایان آن‌ها را بررسی کرد. |
| `backup_repair_notice_title` | Deck links repaired | پیوند دسته‌ها ترمیم شد |
| `backup_repair_notice_text` | While updating, Yamora repaired some deck links that could not be right. Your learning data was kept. | Yamora هنگام به‌روزرسانی چند پیوند نادرست دسته‌ها را ترمیم کرد. داده‌های یادگیری شما حفظ شد. |
| `backup_repair_view` | View details | دیدن جزئیات |
| `backup_exported` | Cards exported. | کارت‌ها خروجی گرفته شد. |
| `backup_export_failed` | The export failed. | خروجی گرفتن ناموفق بود. |
| `backup_saved` | Backup saved. | پشتیبان ذخیره شد. |
| `backup_save_failed` | The backup could not be saved. | پشتیبان ذخیره نشد. |
| `transfer_preview_new_for_all` | A new workspace for each unmatched one | برای هر موردِ بدون تطابق، یک فضای کاری تازه |
| `transfer_restored` (plural) | Restored %d cards from the backup. | %d کارت از پشتیبان بازیابی شد. |
| `transfer_restored_repaired` (plural) | %d deck links from older data were repaired: those decks are now top-level decks. | %d پیوند دسته از داده‌های قدیمی‌تر ترمیم شد: آن دسته‌ها اکنون در سطح بالا هستند. |
| `transfer_count_cards_added` (plural) | %d cards added | %d کارت اضافه شد |
| `transfer_count_schedules` (plural) | %d with their learning progress | %d کارت با پیشرفت یادگیری |
| `transfer_count_reviews` (plural) | %d review records | %d سابقهٔ مرور |
| `transfer_count_decks_created` (plural) | %d decks created | %d دسته ساخته شد |
| `transfer_count_decks_merged` (plural) | %d decks joined with existing decks | %d دسته به دسته‌های موجود پیوست |
| `transfer_count_workspaces_created` (plural) | %d workspaces created | %d فضای کاری ساخته شد |
| `transfer_count_workspaces` (plural) | %d workspaces | %d فضای کاری |
| `transfer_count_card_links` (plural) | %d card links | %d پیوند کارت |
| `transfer_count_books` (plural) | %d reading books | %d کتاب مطالعه |
| `transfer_count_chapters` (plural) | %d chapters | %d فصل |
| `transfer_count_cards_kept` (plural) | %d cards already here kept as they are | %d کارتِ موجود همان‌طور ماند |
| `transfer_count_cards_repeated` (plural) | %d cards repeated in the file added once | %d کارتِ تکراری در فایل یک بار اضافه شد |
| `transfer_count_blank` (plural) | %d rows without a word skipped | %d ردیفِ بی‌واژه رد شد |
| `transfer_count_repaired` (plural) | %d deck links repaired | %d پیوند دسته ترمیم شد |
| `backup_repair_intro` (plural) | While updating, Yamora repaired %d deck links that could not be right. | Yamora هنگام به‌روزرسانی %d پیوند نادرست دسته را ترمیم کرد. |
| `settings_restore_choice_message` (changed) | Merge adds the backup's workspaces, decks and cards to your current data; you see a preview first, and nothing you have is changed. Replace deletes ALL current decks, cards and history first. | ادغام، فضاهای کاری، دسته‌ها و کارت‌های پشتیبان را به داده‌های فعلی اضافه می‌کند؛ ابتدا پیش‌نمایش را می‌بینید و چیزی از داده‌های شما تغییر نمی‌کند. جایگزینی، ابتدا همهٔ دسته‌ها، کارت‌ها و سابقهٔ فعلی را حذف می‌کند. |
