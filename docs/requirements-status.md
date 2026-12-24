# What is supported, and what is not

Every capability asked of OntoBoard, with where it is. **Yes** is implemented and tested;
**Partly** works within the limit written beside it; **No** is not there.

## 1. The board

| Asked for | Status | Where, or what is missing |
|---|---|---|
| A diagram of the ontology you can arrange, in Protégé | Yes | The **OntoBoard** tab: drag, group, frame, align, zoom, search |
| Interactive editing | Yes | An arrow drawn becomes an axiom |
| Properties, individuals and inferences shown | Yes | Inferred edges drawn apart, each explainable |
| It should look like Miro | Partly | Legend, colours by namespace or kind, guides, pinned tooltips, labels you can drag, three arrangements - a Swing board, not a web whiteboard |
| Export the diagram; layout saved | Yes | PNG, SVG, DOT; per ontology |

## 2. ODK projects

| Step | Status | Where, or what is missing |
|---|---|---|
| Create a project without Docker | Yes | **Project → New ODK project…** - ODK v1.6.1's own seed |
| Open an existing project | Yes | **Project → Open existing ODK project…**, **Open from GitHub…** |
| Edit `<ontology>-odk.yaml` in Protégé | Yes | **Project → Project configuration…**, with ODK's own description of each key |
| Find the terms to import | Yes | **Reuse → Find terms in another ontology…** - by kind and in its hierarchy, whole branches, from several ontologies at once; the terms keep their annotations |
| Declare imports and their module types | Yes | **Reuse → Import terms from a list…**, **Reuse → Refresh imports…** |
| See what each import brings | Yes | **Reuse → Imports graph…** - each import's terms, axioms, method, source, repository and version, and which other imports bring the same terms |
| ODK's `make` targets | Yes | **Build and release → Build…** - by OntoBoard itself, in ODK's container or with ODK's tools |
| Run your own scripts | Yes | **Project → Project scripts…** - read, edit, make and run them |
| ID ranges | Yes | **Project → ID ranges…** |
| `src/metadata` for OBO Foundry | Partly | ODK writes it; **Check and test → Check project metadata** compares it; nothing edits it |
| `make` not installed | Yes | **OntoBoard → Check requirements…**; OntoBoard runs ODK's targets without it |

## 3. ROBOT operations

| Operation | Status | Where |
|---|---|---|
| measure, report, validate-profile, explain, query | Yes | **Check and test → Measure…**, **Quality report…**, **Profile…**, **Explain…**, **SPARQL…** |
| relax, reduce, materialize | Yes | **Terms → Transform…** |
| export, rename | Yes | **Terms → Export terms…**, **Terms → Rename IRIs…** |
| extract, template, diff | Yes | **Reuse → Import terms from a list…**, **Knowledge graph → Build from sheets…**, **Build and release → Compare releases…** |
| reason, merge, annotate | Partly | Inside Build and Release; not menu items of their own |

## 4. Releases

| Asked for | Status | Where |
|---|---|---|
| A published version apart from the edit file | Yes | **Build and release → Release…** - ODK's `prepare_release`, committed and tagged |
| Dated or semantic versions, the user's choice | Yes | The Release dialog; the default follows what the ontology already declares |
| Refuse to publish something broken | Yes | ODK's test first; a release that drops a published term stops |
| Release notes; compare releases | Yes | `CHANGES.md`; **Build and release → Compare releases…** |

## 5. Knowledge graphs and spreadsheets

| Asked for | Status | Where |
|---|---|---|
| A graph from ROBOT templates | Yes | **Knowledge graph → Build from sheets…** |
| Edit sheets inside Protégé | Yes | **Knowledge graph → Edit sheets**: cells, fill-down, undo, suggestions as you type, findings marked in the cell |
| The sheets' graph, with or without the ontology | Yes | *Graph* in **Knowledge graph → Edit sheets** - unsaved edits included, nothing written |
| Identifiers generated | Yes | *Generate IRIs...* - ID range, numbering, timestamp, UUID, slug |
| Edit the template rows | Yes | Checked against ROBOT's own validation as you type; forms and properties suggested, and a property the build cannot find marked on its column |
| An Excel workbook | Partly | *Import Excel…* reads `.xlsx` into `.tsv`; it does not write `.xlsx` |
| Who added what, when | Yes | *Record who*, and **Record who edits terms…** for terms |

## 6. Patterns

| Asked for | Status | Where |
|---|---|---|
| A design-pattern library, with MWO, PMDco and NFDIcore | Yes | **Reuse → Pattern library…** - 162 patterns, filtered by publisher, category and domain, each with its source, reference and licence |
| Search, suggestions, your own patterns | Partly | Suggestions saturate on a large ontology |
| DOSDP templates | Partly | Built as ODK builds them; nothing writes or edits one |

## 7. Collaboration and git

| Asked for | Status | Where |
|---|---|---|
| Several people live, with cursors | Partly | **Collaboration…** - four kinds of axiom travel |
| Warn when two people edit one term | Partly | An *editing* badge; nothing prevents it |
| git, pull requests | Yes | **Git…**, **Pull request…** |
| Review a pull request | No | The browser's job |

## 8. Reasoning and documentation

| Asked for | Status | Where |
|---|---|---|
| Protégé's reasoners, Konclude | Yes | **Check and test → Reason with Konclude…** |
| Koncludix `materialize` | Partly | Offered; not verified end to end |
| Explain an inference | Yes | **Check and test → Explain…**, and per edge on the board |
| Ontology documentation | Yes | **Build and release → Documentation…** (Widoco); not multi-version |

## 9. The assistant

| Asked for | Status | Where, or what is missing |
|---|---|---|
| Suggestions you decide on | Yes | The [assistant](assistant.md)'s cards: definitions, axioms, classes and relations, checked by the reasoner; **Accept**, **Reject**, **Revise…**, or **Accept all** as one change |
| See an answer before it is written | Yes | **Show on the board** draws its classes and lines dashed, to accept, reject or rename there |
| Ask about a failed build or check | Partly | **Ask the assistant** on results, the release's refusals and failed project scripts; not on the Sheets tab's findings, *Find terms* or competency questions |
| A record of what was decided | Yes | A table beside each saved conversation, and a summary of them all in the column's *History* |
| A model on your own machine | Yes | Ollama or LM Studio; **Local models only** keeps the ontology away from cloud models |
| See exactly what is sent | Yes | **What is sent**, beside **Send**: the destination, the context and your message |
| Your API key kept off the disk | Yes | In memory for the session, in an environment variable, or - with **Remember the key** - in the operating system's own store: Windows' data protection, the macOS keychain, the Secret Service on Linux. Plain text in Protégé's preferences only where no store works, and Settings says so |

## 10. Installing

| Asked for | Status | Where, or what is missing |
|---|---|---|
| Install and update from Protégé's plugin installer | Yes | Paste the address in [Getting started](getting-started.md#install) into **Plugin registry**; **File → Check for plugins…** offers each release |
| Listed in Protégé's default plugin list | No | Not submitted yet ([how](protege-registry.md)) |

## Not supported

Writing `.xlsx`; SSSOM mappings; editing DOSDP patterns; editing OBO Foundry metadata; reviewing
pull requests in Protégé; individuals, data properties, annotation properties or imported terms
from the assistant.

## Reported, not yet re-checked

- *Import terms…* can overwrite a hand-maintained term list.
- A *Rename IRIs…* can leave references behind in a sheet that was not open.
- An `AI` column whose prefix cannot be resolved.
- Several patterns collapsing onto one import module.
