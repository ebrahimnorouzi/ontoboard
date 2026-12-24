# Limitations and Roadmap

What OntoBoard does not do today, and the constraints of what it does.

## Protégé plugin

### Not implemented

- **Asked for by testers, not built yet:** *History* and *Compare releases* for properties and
  individuals; *Obsolete…* moving a term's subclasses and references to its replacement; a
  contributor's mode, creating the GitHub repository and pushing without a terminal, and a
  beginner mode; bring to front and send to back for frames and notes.
- **No mappings, no DOSDP pattern editing, no pattern mining.** There is no SSSOM support: a
  mapping is an annotation only. A project's DOSDP patterns are built as ODK builds them, but
  nothing in OntoBoard writes or edits a pattern file.
- **The [assistant](assistant.md) suggests; you decide.** It answers questions, explains reasoner
  problems and suggests changes as cards: new classes and relations, terms to reuse, tests for
  competency questions, rows and fixes for a sheet, and the project's next step. It does not add
  individuals, data properties or annotation properties, and it imports nothing itself: a reuse
  card opens *Import terms*, where you press *Import*. A sheet card sets a cell or adds a row; it
  does not delete a row or change a sheet's headings, template or identifiers. A step card's run
  is not undone, and *What next?* sees only the *Build* and *Release* run on this computer. On
  Protégé 5.5.0 on macOS it can reach only local models. A reasoner problem it explained is
  checked again by running the reasoner, which takes as long as the reasoner does. A result dialog
  it was asked about stays where it was, and on a small screen can cover part of the column until
  it is moved.
- **Turning an ontology into an ODK repository records earlier versions as published.** They are
  not rebuilt and their imports are not turned into modules; the current version is released only
  when ODK's test passes on it - see [working with ODK](odk-workflow.md#with-its-history-turn-an-ontology-into-an-odk-repository-since-11330).
- **Find terms gives up on a server after 30 seconds.** Load a downloaded copy instead.
- **Live collaboration carries four kinds of axiom:** declarations, `SubClassOf`, class assertions
  and annotation assertions. Equivalence and disjointness are the practical loss; the rest is
  counted in the status bar. Use git for those. See [collaboration](collaboration.md).
- **No discussion threads inside the ontology.** A term links to its issue with
  *Terms → Discussion link…*; the discussion stays in the tracker.
- **Pull requests are opened, not reviewed.** *Pull request…* opens one and lists what is open;
  reviewing and merging happen in the browser.
- **One documentation page per ontology.** *Build and release → Documentation…* makes and opens
  the page; Widoco's versioned and multi-language sites are not driven from here, and the CI
  workflow does not publish it.
- **Nothing prevents two people editing one term.** A peer who changed a term in the last five
  minutes is shown as *editing* it.

### Known constraints

**ROBOT and ODK**

- **ROBOT inside OntoBoard is 1.9.8; ODK v1.6.1's image has 1.9.10.** 1.9.10 cannot write OBO on
  Protégé 5.5.0's OWL API. On the projects compared, both write the same files.
- **OntoBoard's own engine runs ODK's Makefile and a project's own rules when every line of them
  can run here.** A target with a line it cannot run is not offered, and the reason names the
  line or the program. Of ODK's 79 sample configurations, 74 run every target of *Build*,
  *Release* and *Refresh imports* by OntoBoard itself
  ([details](measurements.md#what-ontoboards-own-engine-runs-of-odks-79-sample-configurations)).
  [Who runs ODK's targets](odk-workflow.md#who-runs-odks-targets) has the order.
- **What still needs ODK's container** (or ODK's own tools, on Linux and macOS): ODK's SSSOM
  targets, the `db` export, and `public_release` for a project on `github_curl` or `github_python`.
  A project's own `release.sh` runs by OntoBoard itself when every line of it can; a line it cannot
  run is named before anything runs.
- **`update_patterns` and `public_release` run by OntoBoard itself where a project's own script or
  rule calls them**; *Build* offers the checks, not these. `update_patterns` fetches with
  OntoBoard's own `wget`. `public_release` runs the GitHub CLI you have signed in - OntoBoard holds
  no GitHub token - and asks before it creates the release.
- **Build passes ODK's four switches and no other variable:** `IMP`, `MIR`, `PAT` and `COMP`.
- **ODK's `test` fetches the imports again on every run.** Use *Check quickly (keeps the imports
  as they are) - make test_fast*, or untick *Build the import modules again*.
- **Refreshing every import keeps no copy when a download fails**, because ODK's
  `refresh-imports` empties `mirror/` first. Refreshing one import keeps its copy, and
  *Refresh imports...* offers to build from it.
- **DOSDP-Tools is downloaded on first use** (119 MB, into `.ontoboard/tools` in your home
  folder) and needs Java 11: Protégé 5.5.0 needs a Java 11 on the machine. OntoBoard's own check
  of pattern files agrees with ODK's on 191 recorded cases; on other patterns they may differ.
- **Run by OntoBoard itself, ROBOT has Protégé's memory.** For a large import raise Protégé's
  heap: `max_heap_size` in `conf/jvm.conf` for Protégé 5.6; the `-Xmx` line of
  `Protege.l4j.ini` (or `run.bat`) for Protégé 5.5.0.
- **Build checks consistency with ELK**, as ODK does; HermiT is asked as well, for ten seconds,
  on ontologies of up to 20,000 logical axioms. **Release asks the reasoner you choose** (the
  project's own, else HermiT) before anything is built, within a time limit; one that does not
  finish in it is said, and you decide.

**Releases**

- **A Build or Release kept running behind** - *Keep working* - builds from the files as they are
  on disk; changes saved meanwhile may or may not be in it. A release names what Protégé and the
  sheet editor saved while it ran before it commits; a file saved by another program is not
  known. Anything else that writes the project waits, and quitting Protégé stops the run midway,
  a release's container with it. A release of an ontology outside an ODK project reads the open
  ontology, and keeps its window.
- **A release Protégé was closed during is put back only while its copy is there.** When the
  project opens again, OntoBoard names the files its run changed and offers them back from the
  copy it kept in the system's temporary folder; once the system has cleaned that folder, it lists
  what git says is changed, for `git restore`. A release never puts back the edit file or the
  board's files, which you may have saved meanwhile.
- **A release commits the project's new files under `src/` first**, in a commit of their own; new
  files elsewhere are named but not committed.
- **ODK's `.gitignore` leaves the release files out of git**; *Release...* adds them by name.
- **ODK names the released file after the project's address** (`<uribase>/<id>.owl`), whatever
  the edit file says. OntoBoard warns when the two differ.
- **A project made by OntoBoard 1.135 or before is not built or released until it is carried
  over** with *OntoBoard > Project > Update project files...* (tick *Write the changes*).
- **A project just made shows two small changes at its first *Update project files...***, as
  ODK v1.6.1's own update writes them.

**Protégé 5.5.0** (OWL API 4.5.9)

- **Releases differ from ODK's in a few lines** - the OBO header, string datatypes, the order of
  annotations - with the same content. On Protégé 5.6.9 the files are ODK's.
- **An import whose address moves from http to https cannot be loaded.**
- **A web page sent in place of an import's source is read as an empty ontology.**
- **OntoBoard itself does not write ROBOT's JSON** (it needs Java 11): use Protégé 5.6 or ODK's
  container.
- **On Windows an import file that is not RDF/XML may stay locked for a while** after it was read.
- **On Windows, *Stop* ends a script alone.** The Java 8 that Protégé 5.5.0 brings cannot tell
  which programs a script started, so `make`, ROBOT or Java may run on after *Stop*, or after
  the script's time ran out; the status says so, and the Task Manager shows them. From Java 9
  on, and on Linux and macOS, they are ended with the script.

**ID ranges**

- **Protégé 5.6 asks for your ID range until you have one.** Its own "No Id Range Found For
  Current User" comes up when the project's ranges name nobody of your name. A project made by
  *New ODK project...* has the first range in your name. *Open existing ODK project...* asks
  which is yours where the ranges are ODK's placeholders, and offers you a block of your own
  where they name other editors (nfdicore, MWO, a teammate's project), before the project opens.
  *File → Open...* and *Recent* do not pass through *Open existing ODK project...*: there,
  Protégé's question still comes first, and the range chosen in it is not one the board numbers
  from. *Project → ID ranges...* allocates yours, and then Protégé stops asking.
- **With readable names, Protégé's own *Add subclass...* still numbers a term from your range**:
  Protégé reads the ranges file of every project that has one, and the switch that stops it is
  one for all of Protégé. Make terms on the board; *Rename IRIs... → Readable names from labels*
  names those no release has carried - and nothing while a release's file is on GitHub only, until
  History has fetched it.
- **Sheets keep their own choice of identifiers**, per sheet, in a project with readable names.
- **The board creates terms only from your own identifier block.** Without one, *No identifiers
  for you yet* until *Project → ID ranges...* allocates one.

**History and Compare**

- **A working copy is compared as ODK's full release would hold it** - its imports folded in,
  reasoned with the reasoner *Release...* would use (the project's own, else HermiT), relaxed and
  reduced. A project whose primary release is the base or the simple one may read moves its
  release does not hold.
- **A reasoner that does not finish within three minutes is left**, as *Release...* leaves it, and
  the working copy is compared without reasoning; the status line says so. *Compare without
  reasoning* does the same sooner.
- **History names a property or an individual by its identifier**; *Compare releases* names both.

**Spreadsheets and the knowledge graph**

- **A graph built before 1.156.0 has no record of what its sheets added.** Its first build asks
  whether what the sheets produce, which the graph already has, is theirs; a label corrected in a
  sheet before that build stays beside the new one, to be removed by hand once -
  [how a build replaces](knowledge-graph.md#4-build-the-graph).
- **An axiom asserted by hand that equals one a sheet added goes with it** when the sheet stops
  saying it. The preview lists it first, and *Edit → Undo* brings it back.
- **A sheet deleted or moved away keeps what it built until a folder is built**: a build of one
  sheet leaves it, and says so; *Add every sheet in its folder* offers to take it away, and a moved
  sheet keeps, under its new path, what it still says.
- **The identifiers' prefix must be declared in the graph file**, exactly, final slash included.
  *Edit sheets* offers to declare the one its sheets use.
- ***Build from sheets...* types a value only when the cell says so**
  (`2026-11-01T18:00:00^^xsd:dateTime`).
- **The sheet editor looks for templates in four places**; others are opened with *Open folder...*.
- **Protégé's *Exit* asks only about ontologies.** A sheet's unsaved changes, yours or a sheet
  card's, are not written to the sheet when Protégé closes. They are kept aside, in
  `~/.ontoboard/sheet-drafts`, and the next time those sheets open you are asked to restore or
  discard them.

**Other**

- ***SPARQL...*'s checks ask what is asserted**, as ODK runs them; a query can ask over what the
  reasoner concludes too (*Ask about*).
- ***Check requirements...* does not check** git, the GitHub CLI, Widoco, Konclude or
  DOSDP-Tools.
- **Documentation has no changelog until the previous release is published.**
- ***Share → Git... → Commit everything* commits every file git does not ignore**, the page
  *Documentation...* writes in `build/` included.
- **Edits made in Protégé's own editors are stamped with their author** only once the OntoBoard
  tab has been shown in the session.
- **Some clones get no exclude rules for the assistant's private conversations** - one reached
  through a junction, a `subst` drive or a bind mount.
- **A built-in role's file named in other capitals is a role of its own.** Name role files in
  lower case.
- **Protégé 6 is not supported.** It ships OWL API 5; OntoBoard and the ROBOT inside it are built
  on OWL API 4.
- **The plugin's OWL 2 DL check and `robot validate-profile` disagree on an undeclared annotation
  property**, on purpose: the plugin checks the ontology as edited.
- **ROBOT operations that need RDF4J (Rio) cannot run inside the bundle**, on either Protégé.
- **Guava is pinned to 18.0**, the version Protégé ships.
- **The board:** layout is kept in a sidecar file, so it is not interoperable with CoModIDE; a
  crash while writing it can lose layout, never the ontology; a punned IRI resolves either way for
  selection; a board shows up to 1,500 terms, and on one with more than 150 relations they are
  drawn straight; literals and annotations are not drawn; a board's settings for the project are
  kept in a file of their own beside the board's file too (`<edit file>.ontoboard-look.json`), as
  OntoBoard 1.154.0 drops them from the board's file when it saves it. See
  [what the board draws](canvas.md).
- **The bundle is about 64 MB**, because ROBOT runs inside it.

### What is tested where

| | Windows | Linux | macOS |
|---|---|---|---|
| **Unit tests** | every push (CI), and before every release | every push (CI, under xvfb) | pull requests to `main` and tags (CI) |
| **Smoke in Protégé** - the jar resolves at its version, the self-check and the self-test pass | 5.6.9 and 5.5.0: every push (CI), and a receipt per release | 5.6.9 and 5.5.0: every push (CI, under xvfb), and by hand in WSL | 5.6.9: pull requests to `main` and tags (CI) |
| **By hand**, on a probe that drives Protégé | yes | yes, in WSL | no |

- The smoke is `tools/smoke.ps1 -SelfTest` on Windows and `tools/smoke.sh --self-test` elsewhere: a
  startup self-check, nine menu items, ODK's test run by OntoBoard itself, and both tabs.
- Podman, and ODK's own tools on Linux or macOS, were not tried.
- The comparisons with ROBOT and ODK in ODK's image are skipped where Docker is absent; the
  comparisons with their recorded runs are not.
- Most of the Swing UI is checked by hand, on Windows and Linux. Nothing is checked by hand on a
  Mac.

## Web application

The web application is no longer in this repository; its last state is the tag `web-app-final`
(see [feature parity](feature-parity.md)).

## Roadmap

- **Collaboration vocabulary:** equivalence and disjointness in live sessions. Needs rescoping
  before anything is built.

Done: opening pull requests (1.101.0), Widoco documentation (1.103.0), an advisory *editing*
claim instead of locks (1.104.0), and *Check and test → Check project metadata* in place of an
editor for `src/metadata` (1.102.0).
