import json, os, sys
out = sys.argv[1]
T = 1_767_225_600_000  # 2027-01-01 00:00 UTC
def deck(i, name, parent=None, ws=1, at=None): return dict(id=i, name=name, description="", createdAt=at or T + i, languagePairId=ws, parentId=parent)
def card(i, d, word, meaning, at=None): return dict(id=i, deckId=d, word=word, meaning=meaning, createdAt=at or T + i, updatedAt=at or T + i)
def sched(c, state="NEW", interval=0, reps=0, due=0): return dict(cardId=c, state=state, dueAt=due, repetitions=reps, lapses=0, intervalDays=interval, easeFactor=2.5, learningStepIndex=0)
def log(i, c, at, prev, nxt): return dict(id=i, cardId=c, rating=3, reviewedAt=at, previousIntervalDays=prev, nextIntervalDays=nxt)

base = dict(version=3, exportedAt=T,
    languagePairs=[dict(id=1, sourceCode="fa", targetCode="en", createdAt=T, name="", mode="LANGUAGE")],
    decks=[deck(1, "English File"), deck(2, "Unit 1", 1), deck(3, "Vocabulary", 2), deck(4, "Unit 2", 1),
           deck(5, "Travel"), deck(6, "Airport", 5)],
    cards=[card(101, 3, "resilient", "مقاوم"), card(102, 3, "brave", "شجاع"), card(103, 3, "calm", "آرام"),
           card(104, 4, "curious", "کنجکاو"), card(105, 5, "ticket", "بلیت"), card(106, 5, "luggage", "چمدان"),
           card(107, 5, "passport", "گذرنامه"), card(108, 6, "gate", "گیت"), card(109, 6, "boarding pass", "کارت پرواز")],
    schedules=[sched(101, "REVIEW", 12, 4, T + 5 * 86_400_000), sched(102), sched(103, "REVIEW", 4, 2, T + 86_400_000)] + [sched(c) for c in range(104, 110)],
    tags=[dict(id=1, name="adjective")], cardTags=[dict(cardId=c, tagId=1) for c in (101, 102, 103)], cardLinks=[],
    reviewLogs=[log(1, 101, T - 30 * 86_400_000, 0, 1), log(2, 101, T - 29 * 86_400_000, 1, 4), log(3, 101, T - 25 * 86_400_000, 4, 12), log(4, 103, T - 4 * 86_400_000, 1, 4)],
    readingBooks=[], readingChapters=[])

merge = dict(version=3, exportedAt=T + 1000,
    languagePairs=[dict(id=1, sourceCode="fa", targetCode="en", createdAt=T, name="", mode="LANGUAGE"),
                   dict(id=2, sourceCode="de", targetCode="en", createdAt=T, name="Deutsch", mode="LANGUAGE")],
    decks=[deck(10, "English File"), deck(11, "Unit 1", 10), deck(12, "Vocabulary", 11), deck(13, "Grammar", 11),
           deck(14, "Unit 3", 10), deck(15, "Reading", 14), deck(16, "Travel"), deck(17, "Phrases", 16),
           deck(20, "Verben", None, 2), deck(21, "Unregelmäßig", 20, 2)],
    cards=[card(1, 12, "resilient", "a different meaning"), card(2, 12, "Brave ", "another"), card(3, 12, "determined", "مصمم"),
           card(4, 14, "library", "کتابخانه"), card(5, 14, "library", "کتابخانه"), card(6, 15, "novel", "رمان"), card(7, 15, "chapter", "فصل"),
           card(8, 17, "Where is the gate?", "گیت کجاست؟"), card(9, 17, "One ticket, please", "یک بلیت، لطفاً"),
           card(10, 21, "sein", "to be"), card(11, 21, "haben", "to have")],
    schedules=[sched(1), sched(3, "REVIEW", 9, 3, T + 3 * 86_400_000)],
    tags=[dict(id=1, name="adjective")], cardTags=[dict(cardId=1, tagId=1), dict(cardId=3, tagId=1)],
    cardLinks=[dict(cardId=3, linkedCardId=1)],
    reviewLogs=[log(1, 1, T - 2 * 86_400_000, 0, 1), log(2, 3, T - 10 * 86_400_000, 0, 3), log(3, 3, T - 7 * 86_400_000, 3, 9)],
    readingBooks=[dict(id=30, title="Short Stories", description="", createdAt=T, updatedAt=T, deckId=14, workspaceId=1)],
    readingChapters=[dict(id=31, bookId=30, title="The Library", orderIndex=0, content="A short story.", createdAt=T, updatedAt=T, deckId=15)])

def write(name, obj):
    with open(os.path.join(out, name), "w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, indent=1); f.write("\n")
write("b26-base.json", base)
write("b26-merge.json", merge)

rows = []
for branch, first, deep in (("Spanish", "hola", ("adiós", "gracias")), ("French", "bonjour", ("merci", "au revoir"))):
    rows.append((first, [branch, "Level 1"]))
    for w in deep: rows.append((w, [branch] + ["Level %d" % i for i in range(1, 11)]))
def q(s): return '"' + s.replace('"', '""') + '"' if any(c in s for c in ',"\n') else s
with open(os.path.join(out, "b26-cards.csv"), "w", encoding="utf-8") as f:
    f.write("deck,word,meaning,deckPath\n")
    for w, path in rows: f.write(",".join([q(path[-1]), q(w), q("—"), q(" › ".join(path))]) + "\n")
with open(os.path.join(out, "b26-not-a-card-file.json"), "w", encoding="utf-8") as f:
    f.write('{"version":1,"cards":5}\n')
print("ok")
