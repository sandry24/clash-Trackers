# Changing things without a new app version

The app reads two small settings files from this repository. Edit the file, commit it, and phones pick it up the next
time the app opens (about once a day). A file that is broken or unreadable is ignored, so a typo cannot break the app.

Dev builds read the `dev` branch. Release builds read `main`, so a change reaches them after it is merged.

The "Game data log" card in the developer options shows what each check did (updated, no change, or failed), and
"Fetch online wishes now" in the festival section fetches straight away.

## `config/seasons.json` - header decoration dates

```json
{ "version": 1, "decor": [
  { "id": "WITCH_HAT", "from": "10-24", "to": "11-01" },
  { "id": "DIYA", "rule": "diwali", "before": 1, "after": 2 }
] }
```

- `id` is one of `SANTA_HAT`, `PARTY_HAT`, `WITCH_HAT`, `DIYA`, `LANTERN`.
- A day range uses `"from"` and `"to"` as `MM-dd`. A range may wrap over New Year (`12-31` to `01-02`) and may be at most 14 days.
- A moving festival uses `"rule": "diwali"` or `"lunar_new_year"` with `"before"` and `"after"` days (0 to 7).
- `"enabled": false` switches a decoration off.
- A decoration the file does not mention keeps its built-in dates. The pictures are inside the app, so a brand new decoration still needs an app update.

## `config/festivals.json` - wishes

Same format as `app/src/main/assets/festivals.json`, but it is an override:

- An entry with the **same `id`** as a bundled festival replaces it, so use this to improve wording, dates or rules.
- A **new `id`** adds a festival.
- To switch a bundled festival off, include it with `"enabled": false`.
- Entries you leave out stay as they are in the app.
- Keep it under 80 entries and 300 KB. Use only the placeholders the app already fills in (`{username}`, `{name}`, `{year}`, `{th}`, `{idleBuilders}`, `{capitalHall}`, `{builderHall}`, `{warStars}`).
- `app/src/test` has a test that checks both files, so run the build before merging a change.
- The files are public: nothing private belongs in them.
