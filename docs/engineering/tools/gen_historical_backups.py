"""Writes one synthetic full backup per historical database schema (v1a..v10): every record has exactly the columns its
table had in that schema version (from the committed Room schema exports), so the readers are tested against each shape.
Usage: gen_historical_backups.py <repo root>"""
import json, os, sys
root = sys.argv[1]
legacy = os.path.join(root, 'app/src/test/resources/legacy/historical-schemas')
current = os.path.join(root, 'app/schemas/com.rahmanilab.yamora.data.local.YamoraDatabase')
out = os.path.join(root, 'app/src/androidTest/assets/historical-backups')
os.makedirs(out, exist_ok=True)
versions = [(v, os.path.join(legacy, v + '.json')) for v in ['v1a', 'v1b', 'v2', 'v3', 'v4', 'v5', 'v6', 'v7', 'v8']]
versions += [('v9', os.path.join(current, '9.json')), ('v10', os.path.join(current, '10.json'))]
KEYS = [('language_pairs', 'languagePairs'), ('decks', 'decks'), ('cards', 'cards'), ('card_schedule', 'schedules'),
        ('tags', 'tags'), ('card_tag_cross_ref', 'cardTags'), ('card_links', 'cardLinks'), ('review_logs', 'reviewLogs'),
        ('reading_books', 'readingBooks'), ('reading_chapters', 'readingChapters')]

# Columns stored as TEXT that the entities serialize as JSON arrays (type-converted lists), as the genuine Lexico 1a file
# shows: their value in a backup is a list.
LISTS = {'examples', 'synonyms', 'antonyms', 'collocations', 'wordForms'}

def default(field):
    if field['columnName'] in LISTS: return []
    if not field.get('notNull'): return None
    return {'TEXT': '', 'INTEGER': 0, 'REAL': 0.0}[field['affinity']]

def rows(table, fields, has):
    names = [f['columnName'] for f in fields]
    nested = 'parentId' in [c for c in has['decks']]
    meaning = 'persianMeaning' if 'persianMeaning' in has['cards'] else 'meaning'
    wanted = {
        'language_pairs': [dict(id=1, sourceCode='fa', targetCode='en', createdAt=1, name='Main', mode='LANGUAGE')],
        'decks': [dict(id=1, name='Book', description='', createdAt=1, languagePairId=1, parentId=None),
                  dict(id=2, name='Unit', description='', createdAt=2, languagePairId=1, parentId=1 if nested else None),
                  dict(id=3, name='Lesson', description='', createdAt=3, languagePairId=1, parentId=2 if nested else None)],
        'cards': [dict(id=10, deckId=3, word='resilient', **{meaning: 'tough'}, synonyms=['hardy'], createdAt=10, updatedAt=11, cardType='VOCABULARY'),
                  dict(id=11, deckId=2, word='brave', **{meaning: 'bold'}, createdAt=12, updatedAt=12, cardType='VOCABULARY'),
                  dict(id=12, deckId=1, word='calm', **{meaning: 'quiet'}, createdAt=13, updatedAt=13, cardType='VOCABULARY')],
        'card_schedule': [dict(cardId=10, state='REVIEW', dueAt=99, repetitions=4, lapses=1, intervalDays=12, easeFactor=2.5, learningStepIndex=0, lastReviewedAt=50),
                          dict(cardId=11, state='NEW', dueAt=0, repetitions=0, lapses=0, intervalDays=0, easeFactor=2.5, learningStepIndex=0),
                          dict(cardId=12, state='NEW', dueAt=0, repetitions=0, lapses=0, intervalDays=0, easeFactor=2.5, learningStepIndex=0)],
        'tags': [dict(id=5, name='adjective')],
        'card_tag_cross_ref': [dict(cardId=10, tagId=5), dict(cardId=11, tagId=5)],
        'card_links': [dict(cardId=10, linkedCardId=11), dict(cardId=11, linkedCardId=10)],
        'review_logs': [dict(id=1, cardId=10, rating=3, reviewedAt=40, previousIntervalDays=3, nextIntervalDays=7),
                        dict(id=2, cardId=10, rating=4, reviewedAt=50, previousIntervalDays=7, nextIntervalDays=12)],
        'reading_books': [dict(id=7, title='Reader', description='', createdAt=1, updatedAt=1, deckId=1, workspaceId=1)],
        'reading_chapters': [dict(id=8, bookId=7, title='One', orderIndex=0, content='text', createdAt=1, updatedAt=1, deckId=2)],
    }[table]
    return [{f['columnName']: r.get(f['columnName'], default(f)) for f in fields} for r in wanted]

for label, path in versions:
    db = json.load(open(path, encoding='utf-8'))['database']
    tables = {e['tableName']: e['fields'] for e in db['entities']}
    has = {t: [f['columnName'] for f in fs] for t, fs in tables.items()}
    fmt = 1 if 'language_pairs' not in tables else (2 if db['version'] <= 8 else 3)
    backup = {'version': fmt, 'exportedAt': 1}
    for table, key in KEYS:
        if table in tables: backup[key] = rows(table, tables[table], has)
    with open(os.path.join(out, label + '.json'), 'w', encoding='utf-8') as f:
        json.dump(backup, f, ensure_ascii=False, indent=1)
        f.write('\n')
    print(label, 'schema', db['version'], 'format', fmt, sorted(backup))
