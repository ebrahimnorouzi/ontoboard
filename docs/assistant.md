<!--
  Written for: domain experts and ontology experts using OntoBoard, who want to try the assistant
  and need to know exactly what it sends, where a key goes, and what it will not do.
-->

# The assistant

The OntoBoard tab has an **Assistant** column to the right of the board, and the **Sheets** tab has
one beside the sheet editor. Ask it about the selected term or your ontology, or have it explain a
reasoner problem in plain language. It works with a
cloud model (you bring an API key) or with an open-source model on your own machine through
[Ollama](https://ollama.com).

It can also **suggest changes**: a definition, a better label or comment, OWL written from a
sentence of yours, the repair of a reasoner problem, a term to reuse from another ontology, a test
for a competency question, rows and fixes for a sheet, and the project's next step. Each
suggestion is a card in the conversation. **Nothing changes until you press Accept**, and each
kind of card says what takes it back: for a change to the ontology, one *Edit → Undo*
([every card's Undo](#taking-a-change-back)).

*OntoBoard → Assistant* has it from anywhere in Protégé:

- **Show the assistant** brings the OntoBoard tab forward with its Assistant column, or, asked
  from the Sheets tab, shows that tab's column. Where the column was closed, Protégé lets you place
  it again.
- **Set up a model...** opens the assistant's Settings at the model.
- **Ask about the selected term...** opens the question box with the term selected on the board,
  or in a hierarchy, as the question's first chip.
- **What next?** works out where the project stands and names its one next step, with or without a
  model ([below](#what-next)).

## Setting up a model

Open the **Settings** tab beside the **Assistant** tab, or
*OntoBoard → Assistant → Set up a model...*.

### Ollama on your own machine

With Ollama, nothing leaves your computer.

1. Install Ollama and download a model, for example `ollama pull llama3.1`; start it with
   `ollama serve` if it is not running.
2. In Settings, choose **Ollama** as the kind (the address is `http://localhost:11434`), press
   **Fetch the list**, pick the model and press **Save**.
3. **Context length** is how much text the model reads at once, 8,192 tokens by default. A
   question bigger than that is not sent, and OntoBoard says so.
4. Without a graphics card a model reads slowly. OntoBoard waits 5 minutes for the first word; if
   nothing comes, send less context or use a smaller model.

### A cloud model

Choose a **Preset**; it fills in the kind, the address and the environment variable the key is
read from:

| Preset | Address | Key variable |
|---|---|---|
| Anthropic | `https://api.anthropic.com` | `ANTHROPIC_API_KEY` |
| OpenAI | `https://api.openai.com/v1` | `OPENAI_API_KEY` |
| Google Gemini | `https://generativelanguage.googleapis.com/v1beta/openai` | `GEMINI_API_KEY` |
| OpenRouter | `https://openrouter.ai/api/v1` | `OPENROUTER_API_KEY` |
| Mistral | `https://api.mistral.ai/v1` | `MISTRAL_API_KEY` |
| LM Studio | `http://localhost:1234/v1` | (none) |
| Ollama | `http://localhost:11434` | (none) |

Any other server that speaks the OpenAI API works as **OpenAI-compatible** with its address. Pick
the preset first, then paste your key, fetch the model list, pick a model and save. A preset
starts a new connection; a saved one stays as it was.

**Test connection** asks the server for its list of models and nothing else: no tokens, nothing
about your ontology. *OntoBoard → Check requirements…* shows the same check as **Assistant model**.

### Where your key is kept

OntoBoard takes the first of:

1. **The key you typed in this session**, kept in memory and forgotten when Protégé closes - the
   default;
2. **the connection's environment variable**, `GEMINI_API_KEY` for example; Settings says when
   one is used;
3. **a remembered key**, if you tick **Remember the key on this computer**: kept in your
   operating system's own store for your account. Unticking the box erases it.

On Windows a remembered key is protected by Windows' data protection (DPAPI): the protected copy
is kept in Protégé's preferences, and only your Windows account can turn it back into the key. On
macOS it is kept in your login keychain, and on Linux in your keyring, through the Secret Service
(`secret-tool`). That keeps it from other accounts on the computer and from copies of the disk or
of Protégé's preferences; a program running as you can still ask the store for it. Where no
store works - Linux without `secret-tool`, for example - the key is stored **as plain text** in
Protégé's preferences, where anything running as you can read it, and Settings says so beside
the box, with the reason.

A key that an OntoBoard before 1.160.0 remembered moves to the store when Protégé starts: it is
read back from the store and compared before the plain copy is erased, and a store that gives
back anything else leaves it where it was, and Settings says why. Reading the store takes a few
seconds after Protégé starts; the assistant's column takes the key when it arrives. An older
OntoBoard opened afterwards finds no key there and asks for it again.

A key goes only to the host it was given for. It never appears in "What is sent", a saved
conversation or a log, and nothing OntoBoard writes into your project holds one: before a
conversation is written, every key OntoBoard knows is replaced by `(your key)`, anything shaped
like a cloud, GitHub or GitLab key by `(a key)`, and a name and password in an address by
`(credentials)`.

## What is sent

By default a question sends only the **selected term and its neighbourhood**: its labels,
definition, comments and synonyms; its axioms, written with labels; its parents, children and
siblings; the terms its axioms mention, with one line of their definitions; and the ontology's IRI
and title. The whole ontology is never sent unless you choose to send it.

The **context chips** above the input show what goes with your next question. The first follows
your selection. **Add selected** keeps a term; typing a name adds one; **More ▾** adds the class
hierarchy or the whole ontology, showing its size first; on the board, right-click a term and
choose **Add to assistant context**: it goes to the column in the board's tab, or to the window's
column where that tab has none. Each chip shows its size in tokens; × removes it.

**What is sent**, beside **Send**, shows the exact request before it goes: the destination and
model, the role's instructions and OntoBoard's fixed rules, the context, the conversation so far
and your message, with `(your key)` where the key goes. The first time in a session you send to a
cloud server, OntoBoard names the server and the size and asks you to confirm.

**Local models only**, a switch in Settings, limits the ontology to models on your machine or your
private network. It is saved in `assistant/project.properties` beside the ontology
(`src/ontology/assistant/` in an ODK repository), so the whole team gets it through git.

Values keep their type (`"9.50"^^xsd:decimal`), and names are written as Protégé writes them in
Manchester syntax (`'cheese topping'`), so an axiom the model copies back is the axiom it saw.

## The conversation

Your messages are on the right, the assistant's on the left; each answer names the model, the time
and the tokens. The line above the input says what is happening ("Waiting for qwen2.5:7b…",
"Checking 1 proposal with HermiT…"), and **Stop** ends an answer, keeping what arrived. An answer
cut at the model's length limit says so, with the limit and where to raise it, and a model that
declines to answer is said too. Claude thinks before it answers and gets room for that beyond the
connection's **Max answer length**, so its thinking does not shorten the answer. The conversation
is kept per ontology until **Clear** or until Protégé closes. The OntoBoard tab's column and the
Sheets tab's show the same conversation: a question, a card or a chip added in one is in the
other, and so are Settings changed in either.

### Saving conversations in the project

Settings → **This project** → **Save conversations in this project** writes each conversation to
`assistant/conversations/` beside the ontology after every answer. It is off by default, and the
switch reaches the team through `assistant/project.properties`. Each person then chooses for their
own conversations:

- **Keep private:** in `assistant/conversations/`, which `assistant/.gitignore` and your clone's
  `.git/info/exclude` keep out of git;
- **Release with the project:** in `assistant/conversations/released/`, which git sees, so they go
  into the repository when you commit;
- **Cancel:** nothing is written.

The choice is kept in your own Protégé preferences, never decided by a colleague, and **Change…**
asks again; what was said before a change keeps its old place. OntoBoard commits nothing. If a
file that keeps conversations out of git cannot be written, or a `.gitignore` takes them back in,
OntoBoard says so.

A file is named after when it started and the connection (`2026-11-06-143012-ollama.md`). It
records the OntoBoard version, the ontology, the connection and role, each turn's context, model,
time and tokens, and what you did with each suggestion. The **History** tab lists the project's
saved conversations; **Save…** writes the one you see to a file of your choice.

Beside each conversation, a table of the same name ending in `.tsv` keeps its decisions, one row
per suggestion: the turn and when it was asked, the model, your question and the chips it was sent
with (*Result: Build failed* for a question about a result), the kind of change (*Set the
definition*, *Add an axiom*, …), the term, the old and new value or axiom, the model's reason,
the reasoner's verdict, what you did and when, how many changes **Accept all** accepted with it
(empty for one accepted on its own), what you changed before deciding ("renamed from 'thin
base'"), and the axioms the change adds and removes. It goes
where its conversation goes, kept private or released, and opens in a spreadsheet: tab-separated,
UTF-8, a value with a tab, a line break or a quote in double quotes. A value starting with `=`, `+`,
`-` or `@` has an apostrophe before it, so that no spreadsheet calculates what a model wrote. A
conversation saved before 1.158.0 has no table.

History's first entry, **All conversations: the decisions**, sums the tables up when the tab
opens: how many conversations were counted (your own kept private, and everyone's released), how
many suggestions were accepted, rejected, sent back for a revision, could not be applied or were
not decided, and the same counts by kind of change and by model. It names a conversation saved
before 1.158.0 as not counted, and a table it could read only in part, with why. **Copy as TSV**
copies every row of every table counted, each with its file and whether it is released, for a
spreadsheet.

It also checks each accepted change against the ontology open now and its imports. A change is
still in effect while every axiom it added is there and none it removed is, whatever annotations
they carry now; otherwise it was undone or changed since. A test is checked by its file: in effect
while the project's `src/sparql` holds it, and removed since once it does not. A sheet change is
checked in the saved sheet, in the folder the Sheets tab opens: a cell while it holds what the card
wrote, at the row the card named, and a new row while a row of the sheet holds its cells. Changes
not yet saved in the Sheets tab are not seen. A test or sheet change whose file is not found is
said as not checked. The copy's `in effect now` column says yes or no for each accepted row. Protégé does not tell OntoBoard what **Edit > Undo** took back,
so this is the ontology's answer when the tab opens; **Refresh** asks again.

## Asking

- **The term's lines.** Each label, definition and axiom of the selected term has a ✦ button:
  **Ask about this line**, **Suggest a better wording**, **Explain this axiom**, **Suggest a better
  axiom**.
- **Suggest a definition** (**Write a definition** when there is none) asks for "A ⟨parent⟩ that
  …", with the term's asserted parent as the genus.
- **Write as OWL…** turns a sentence such as "Every vegetarian pizza has at least one cheese
  topping" into an axiom card. The other terms the sentence names are added as chips, so the
  model uses them instead of inventing names.
- **Explain the reasoner problem…** runs the reasoner chosen in Protégé's Reasoner menu (HermiT
  when none is chosen) and explains the inconsistency, or the unsatisfiable class you pick. On an
  unsatisfiable class, **Why is this unsatisfiable?** does the same at once. The assistant names
  the axiom most likely wrong and offers the repair as a card. Once the logic changes, the reasoner
  is asked again before the problem goes with another question. While the reasoner runs, the
  status line says so, and **Stop** beside it ends the reasoning itself; after 3 minutes it ends
  by itself, and the column says it did not finish.
- **When the assistant needs more**, it says so instead of guessing, and OntoBoard offers
  **Add … and ask again** with the terms it found by exact name.
- **Ask the assistant** is beside *Save report...* on every result that did not finish or finished
  with warnings: a build, a release, the quality report, *Check this ontology*, a fix's own result
  and the rest. The result goes to the column as one chip, *Result: Build failed*. It holds what the
  dialog shows: the summary, the table's first rows and the log's last lines, at most 6,000
  characters, with a line saying what was left out. Every key OntoBoard knows is taken out first.
  The question is "Explain this result: what went wrong, why, and how to fix it". A result asked
  about takes the place of the result chip asked about before, so each question carries one
  result; term chips stay. The dialog then stays open but no longer blocks the rest of Protégé,
  so its Fix buttons can still be pressed. Closing it lets the command that showed it go on,
  whatever other results are still open. A right-click on a row of its table, **Ask the assistant
  about this row**, sends that row, with its term as a chip. The same button is on the refusals
  before anything runs - a build's, a release's, a refresh of the imports', and a save that failed
  before any of them - on the offer to download DOSDP-Tools, and in *Project scripts* after a
  script fails, with its command and the last lines of its output. Asked about, *Cannot build with
  those boxes* does not bring Build's form back in front of the answer. With no model set up, or
  while an answer is still coming, the question waits in the box. The Sheets tab says which: it
  says *Asked the assistant* only once the question is sent.

A plain question works too; any change the model writes comes as a card.

## Suggestions: Accept, Reject, Revise

A card shows what would change (the old value struck through, the new one under it), why, and for
logic what the reasoner says about a copy with the change: "HermiT, on a copy with this change:
Margherita, cheese topping become unsatisfiable." On an ontology that is inconsistent, and stays
so with the change, the check says that it cannot show what the change does to the classes; that
shows once the ontology is consistent. An `only` with no `some` for the same property gets a note
that `only` alone does not say there is a value.

- **Accept** applies it as one change, checked once more against the ontology as it is now.
- **Reject** leaves the ontology as it is.
- **Revise…** asks for another version in your words.

A suggestion can set a label, definition or comment; add a synonym, example or comment; remove,
add or replace one axiom, read with the OWL API's Manchester parser over your ontology's names; or
add a class under its parent, or a relation. A new class or relation is provisional until you
accept it: the same answer's other suggestions may use its name - "Add the class thin base, under
pizza base" beside an axiom about thin bases - but no later answer knows it, and nothing is written
under a provisional name. Any other name not in the ontology is reported, never declared. A
suggestion that cannot be applied as written - an unknown or ambiguous term, a new term whose name
the ontology already has, two new classes each under the other, an axiom that matches nothing, a
value from an import, a value changed since - shows the reason and no Accept.

Accept gives a new class or relation its identifier as **New subclass…** and **Create relation**
on the board do: in an ODK project a number from your ID range, after you claim one if the project
has only ODK's placeholder ranges; elsewhere one made from its name. Its name becomes its English
label. It gets the board's provenance where the project keeps it, and the answer's other
suggestions then use the new identifier. A suggestion that uses a new term waits for it: its Accept
asks you to accept the new term first. Rejecting a new term, or sending it back with **Revise…**,
leaves the suggestions that need it nothing to apply, and each says why. If the identifier made
from a name is one a term of the ontology already has, the card says so, and **Revise…** can ask
for another name.

An answer with two or more open suggestions has a bar above its cards. **Accept all** applies
every open one as one change, so one **Edit > Undo** takes all of it back: each is checked once
more against the ontology as it is now, the new terms are made together, and the suggestions that
use them get their identifiers. It is all or nothing. If one no longer fits, its card says why,
and nothing is applied. Two suggestions that cannot go in together, such as two definitions for
one term in one language, or two that remove the same axiom, are named on the bar, and **Accept
all** waits until you reject one. **Reject all** declines every open suggestion. When an answer
changes the logic or adds terms in two or more suggestions, the reasoner also checks all of them
together on one copy, and the bar shows what it found: "HermiT, on a copy with these 2 changes:
Margherita becomes unsatisfiable." Two axioms can each be harmless alone and not together. The
conversation's Markdown says what was accepted together and what the reasoner found.

While the OntoBoard tab's board is open, the newest answer that adds classes or relations, or adds,
removes or replaces axioms, is drawn on it before anything changes. New classes and lines are
dashed in a colour of their own, a class whose rows change is drawn with them, and a line the
answer would take away is paler, with "remove" on it. A new class stands under its parent, or under
the class it is related to; a class the answer names that is not on the board comes onto it while
the preview shows, at the end of the line the answer draws to it. A bar above the board says what
is proposed - "The assistant proposes 3 classes and 4 lines, dashed." - with **Accept all**,
**Reject all** and **Hide**; the board's key explains the dash. Selecting a term fades the rest of
the board, but not the preview. If none of it is in sight, the board moves to the nearest of its
boxes, once, when the answer comes; while you are dragging something or typing a name on the board,
the preview waits until you have finished.

**Hide** leaves the board as it was, and the answer stays off it while you decide its suggestions in
the column. Otherwise, decide a suggestion in the column and the board drops it; once none is open,
the preview goes. An answer with two or more open suggestions has **Show on the board** on its bar,
to draw it again or to draw an older answer instead, and to move the board back to it. Only one
answer is drawn at a time; switching to another ontology, or **Clear** in the column, takes it off.
An answer that comes while no board is open is drawn once one opens, and **Show on the board** comes
and goes as a board opens and closes. With boards open in two tabs, the one opened last draws the
answer; close it and the other draws it again.
The preview is never part of the board: what the board saves, **Arrange** and an export to DOT leave
it out, while a PNG or SVG exported as it shows has it dashed, as on screen.

Right-click a dashed class or line for the suggestion behind it. The menu names it first, then
offers **Accept this change**, **Reject this change** and **Ask the assistant to revise…**, which do
what its card's buttons do, and **Rename…** for a new class or relation. A rename changes the name
before anything is written: the card, the box and the answer's other suggestions that use it take
the new name, the reasoner's verdicts call the class by it, Accept makes the term under it, and the
conversation's Markdown and its table say "renamed from 'thin base'". A name the ontology or
another open suggestion of the answer already has is refused, and the bar above the board says why.
Where two suggestions draw the same class or line, the menu has one submenu for each; a new class's
box also offers a suggestion that only adds a row to it, such as a value's type on a UML-like board.
A class or line that no single suggestion draws has no such menu, and is decided in the column.
When an Accept from the board applies nothing, the bar says why, and it stays to say so even when
the answer leaves the board with it, until you press **Hide**. Once accepted, from the board or the
column, a new class stays on the board where the preview drew it, and so does a class the preview
brought on for a line you accept. A fold over it opens, and a class already on the board keeps its
place and size. Ctrl+Z on the board takes those places back: the new classes then go where the
board puts [any new term](canvas.md#where-things-go).

What you accept is annotated `dcterms:contributor "OntoBoard assistant (ollama qwen2.5:7b)"`;
Settings → **Name the model on what I accept** switches that off.

## Competency questions

A project's competency questions are kept in two places: its tests, `src/sparql/*.rq`, whose first
line is the question, and the requirements table the guide writes (`| CQ | Question | Story | Test
|`). **More ▾ → Competency questions** asks every question's test of the ontology first - the
asserted axioms with the imports, as Build asks them - and then gives the assistant the result as
a chip: each question answered, not answered yet (with what breaks it), with no test yet, with a
test that names a term the ontology does not have, which passes without answering anything, or
with a test that cannot be asked. A missing term is one in the namespace of the ontology's terms;
the ontology's own IRI, or any other resource a test names as a value, is not. A test that asks
another endpoint (`SERVICE`) is never run: a project test asks the ontology. Each test is given
30 seconds here; one that takes longer is stopped and cannot be asked (*Build* asks it with no
limit). The
states are OntoBoard's; the assistant is told not to decide them again, and says which questions
cannot be answered yet and why.

For a question not answered yet it proposes the axioms that would answer it. For a question with no
test it proposes a **test card**: the question, and one of the six rules of *Write a test from a
question...* with its terms, or a SPARQL SELECT. The card names the file it writes and shows the
query. Its terms must be in the ontology and of the kind the rule asks; SPARQL must be a SELECT
that asks no other endpoint.

**Accept** writes `src/sparql/<name>.rq`, as *Write a test from a question...* does, and in an ODK
project adds the rule that asks the project's questions to its own makefile. It never writes over
another test of the same name. A test is a file, not a change to the ontology, so *Edit → Undo*
does not take it back: the card's own **Undo** removes the file, if it is as the card wrote it.
A file that was there before **Accept**, with the same test, is left as it is.
**Accept all** applies the ontology's changes and leaves a test card to be accepted on its own.

*Write a test from a question...* asks its test without holding Protégé, and a test that does not
pass can be asked about with **Ask the assistant**.

## Terms to reuse

Before you make a term, another ontology may have it already. The assistant chooses terms to reuse
only among those OntoBoard found; it never names one itself. Ask it from two places:

- ***Find terms in another ontology*** has **Ask the assistant** beside **Import**. For the words
  you typed, OntoBoard looks in what the project imports already, in the source shown, and in the
  patterns that have a term of that name.
- **The pattern library**'s details have **Ask the assistant** too. The selected pattern's terms
  are the ones to choose from, and the library closes so that you can use the column.

The question carries a **Terms to reuse** chip, each term with its label, IRI, kind, definition and
where it was found, and the ontology's class hierarchy, so that the assistant can say where a term
would sit. A term the project imports already comes first, and is offered to be used as it is.

The answer comes as **reuse cards**. Each names a term, with its IRI and where it was found, and
how to bring it in: BOT by default, or TOP, STAR, MIREOT or SUBSET. The card says in words what
the method brings - for BOT, the term with everything it says about its ancestors, up to the root,
from a large ontology often hundreds of axioms: how many is known only once *Import terms* has
extracted them, and the assistant is asked not to guess. A term that was not among
those found is not offered. A reuse card imports nothing itself. **Accept** opens *Import terms*
with the term, its source and the method filled in. In an ODK project the form opens at the
nearest ODK kind; a MIREOT card opens at *custom*, cut by MIREOT, since ODK has no MIREOT kind.
You press **Import** there, and *Import terms* says what it wrote. The card counts as accepted once
you do, and stays open if you close the form. A pattern's term opens the pattern library at its
pattern, with the term selected, for its **Import terms**.

An answer may reuse a term and use it at once: "reuse pizza topping; vegetarian pizza has some
pizza topping". The change that uses the term waits for the import: its Accept says what it waits
for until the project's imports bring the term, and then applies it. Rejecting the reuse card
leaves such a change nothing to apply, and it says why. **Accept all** leaves reuse cards, and the
changes waiting for them, to be accepted on their own.

## Sheets

The **Sheets** tab has the assistant's column beside the sheet editor. You can close it there for
good; the OntoBoard tab keeps its column.

- **About a finding:** a marked cell's right-click has **Ask the assistant about this finding**,
  after *Why is this marked?*. **Ask the assistant**, beside the status line, asks about the
  findings of the rows you chose, or of every row with one. *Check sheets...* offers it on its
  result too.
- **For new rows:** a data row's right-click has **Ask the assistant for rows like this**. The row,
  or the rows chosen with it, go with the question, with the labels the sheet's rows have already
  (up to 2,000 characters of them), and the assistant proposes at most five rows.
- **For a fix:** a marked cell whose finding OntoBoard cannot fix itself, such as a wording, a near
  duplicate or a name two terms share, has **Ask the assistant for a fix**.

The question carries a **Rows of ⟨sheet⟩** chip: what each column means, read from its template,
then the rows asked about with the check's findings in them. It holds at most 6,000 characters and
says what it left out ("and 1374 more rows, not sent."). The columns take at most half of it: a
sheet with many long template strings has the rest of its columns named in one line, their
template strings not sent, so the rows still fit. Only those rows are read, and keys are
taken out of the cells.

The answer comes as **sheet cards**: *set a cell* (the sheet, the row, the column, what the cell
held and what it should hold) or *add a row*. A card is checked as the editor checks a fix: the
sheet and the column must be there, the cell must still hold what the assistant read, and every
name it writes must name one thing the sheets or the ontology have. A card that would give a row a
label another row has already, or another term of the open ontology, is refused, and says where
that label is. A card changes data rows only, never the headings or the template, and never
writes an identifier: **Accept** gives an added row its identifier as *Generate IRIs...* would.

**Accept** makes the change in the sheet editor as one change, which the Sheets tab's **Undo**
takes back - the column then says *Taken back in the Sheets tab*, and the card stays accepted -
and the sheets are checked again. Nothing is written to the file until you press
**Save**. With no sheet editor open, Accept offers to open the Sheets tab. **Accept all** makes an
answer's sheet cards as one change, and its bar says that the Sheets tab's Undo takes them back,
not *Edit → Undo*. In an answer that also changes the ontology, each sheet card is accepted on its
own card. The decisions' table records a sheet card as *Change a sheet*: where, what was there and
what is there now. A new row is named by its label, as in `the new row "hawaii" of pizzas`; only a
row with no label cell is "a new row of" its sheet.

## What next?

**What next?**, under the column's **More ▾** and under *OntoBoard → Assistant*, works out where
the project stands without holding Protégé, and asks the assistant about it with a **Project
state** chip. OntoBoard decides the step, not the model, in this order:

1. the guide's next step, while one is not done;
2. **Make the build pass**, or **Finish the release**, when the last *Build* or *Release* here
   failed;
3. **Answer the questions**: a competency question whose test does not pass;
4. **Turn your questions into tests**: a question with no test;
5. **Define your terms**: the ontology's own terms that have no definition;
6. **Import the terms you chose**: a term a reuse card proposed, whose import was not made;
7. **Clean the sheets**: findings in the project's sheets, read from their files where the
   Sheets tab has not been shown yet;
8. **Release the changes**: files changed since the newest release;
9. otherwise, **Nothing waits** - or, when something could not be read (a git that did not
   answer, say), **Nothing waits that OntoBoard could read**, which names it.

If the state cannot be worked out at all, the column says so and why, and What next? can be asked
again after the next change.

The assistant says the step in its own words and offers its button as a **step card**. **Accept**
runs the step as its button does: *Build...*, *Release...*, *Write a test from a question...* and
the rest; the card then reads *Ran*, as OntoBoard cannot tell whether a form the button opened
was cancelled. For **Turn your questions into tests**, *Write a test from a question...* opens on the
first question without a test: its words stay in the question box while you pick the rule and its
terms, so the test is saved under that question. A step card runs only the step OntoBoard offered with that question; any other is
refused. The assistant may add cards for the step, such as a definition, one term at a time, or a
test for a question that has none. Asked again after the project changed, it says what the state
is now. The chip says its facts are read from the project's files at that moment, and names a test
a card of this conversation wrote that is not there any more, as moved or removed outside the
assistant.

With no model set up, the column shows the step and its button above **Set up a model...**, so
What next? works without a model too. The guide's button and a step card run a step the same way.

The state is worked out again when the ontology, the edit file, git's index or HEAD, the tests,
the requirements or the import modules change. The competency questions' tests are asked again
only when the ontology, the tests, the requirements or the import modules change: a save without
edits reads git and the files again, but asks no test. The last *Build* and *Release* are those run on
this computer: OntoBoard keeps each one's result in your own Protégé preferences.

## Taking a change back

| Card | What Accept does | What takes it back |
|---|---|---|
| A label, definition, comment, synonym or example; an axiom; a new class or relation | changes the ontology | *Edit → Undo* |
| **Accept all** over changes to the ontology | changes the ontology, as one change | one *Edit → Undo* |
| A test card | writes `src/sparql/<name>.rq` | the card's own **Undo**, which removes the file if the card wrote it and it is as the card wrote it |
| A reuse card | opens *Import terms*, filled in, where you press **Import** | not *Edit → Undo*: the files *Import terms* wrote stay in the project, as after any import |
| A sheet card, or **Accept all** over sheet cards | changes the sheet in the editor, unsaved: **Save** in the Sheets tab keeps it; Protégé's *Exit* does not ask, but the change is kept aside and offered back the next time the sheets open | the Sheets tab's **Undo** |
| A step card | runs the step | nothing: a run is not undone, and its row in the decisions' table says *ran* |

## Roles

- **Ontology expert:** OWL, BFO and OBO conventions, and the quantifier traps.
- **Knowledge engineer:** asks you one question at a time before suggesting anything.
- **Domain expert:** brings knowledge of the field you name in **Your field**.

Each role is plain text (up to 8,000 characters) you can edit in Settings: **Discard**, **Reset**
and **New role…** do what they say. An edited or new role is saved in `assistant/roles/` beside
the ontology, so the team shares it, or in your Protégé preferences while the ontology has no
file; the line under the text says which. Text you typed and have not saved is kept while Protégé
runs.

Every role gets OntoBoard's fixed rules, shown in "What is sent": the assistant suggests and you
decide; "I don't know" is a good answer; it never writes an IRI it was not shown; it asks for
missing terms; it writes every change as a proposal.

## Task prompts

Each button that asks the assistant something asks it in words of its own, its **task prompt**.
There are 15: explaining an inconsistency, an unsatisfiable class, a result, one of its rows or a
sheet's findings; suggesting a definition, a better wording or a better axiom; writing a sentence
as OWL; revising a suggestion; saying which competency questions the ontology cannot answer yet;
choosing terms to reuse among those OntoBoard found; proposing rows for a sheet, or fixes for its
findings; and saying what comes next in the project. A question you type has none: your words are
the prompt.

Settings → **Tasks** shows each task's prompt, and you can change it. **Save** keeps what you
typed and **Discard** drops it - both wait until you type - and **Reset**, on an edited prompt,
brings OntoBoard's own back. An edited
prompt is saved in `assistant/tasks/` beside the ontology, so the team shares it, or in your
Protégé preferences while the ontology has no file; the line under the text says which, and
whether the prompt is edited.

A prompt fills in what the button knows through placeholders, such as `{subject}` (the term's
name) or `{sentence}`; the page lists each task's. A part written `{?parents}...{/parents}` is
kept only when the term has parents, and `{!parents}...{/parents}` only when it has none. An edit
that leaves a placeholder out is saved, with a warning that the model will not see what it stood
for; a name the task does not have is marked, and sent as written.

OntoBoard's fixed rules go with every request, whatever a prompt says, and cannot be edited.
"What is sent" names the task prompt above a question a button asked, with a short hash of the
prompt's text, and says whether it is edited. A saved conversation records the same with each
turn, and its decisions' table has them in the `prompt` column (`suggest-definition@a1b2c3d4`),
so a decision can be traced to the words that asked for it. A button's question that waited in
the box and was edited before **Send** is still its task's: the saved conversation and the
decisions' table say *edited before sending* (`what-next@a1b2c3d4 edited before sending`).
Emptying the box makes what you type next your own question.

## Comparing models

A benchmark in the repository runs any mix of models on the same cases with the assistant's own
code, and checks what each model produces: whether an explanation names the clash, whether the
model asks for a term it was not shown, whether a definition is one valid card naming the genus,
whether a repair solves the problem without breaking what the ontology needed, and whether an
axiom written from a sentence says exactly that. It asks with OntoBoard's own task prompts, or with
those a project edited (`generate --prompts <the project's ontology>`). See
[benchmarks/assistant](https://github.com/ebrahimnorouzi/ontoboard/tree/main/benchmarks/assistant).

## Limits

- It adds classes and relations (object properties), not individuals, data properties or
  annotation properties, and it imports nothing itself: a reuse card opens *Import terms*, where
  you press *Import*.
- A sheet card sets a cell or adds a row; it does not delete a row, or change a sheet's headings,
  template or identifiers.
- A step card's run is not undone.
- *What next?* sees only the *Build* and *Release* run on this computer, not those run in CI or by
  a colleague.
- It reads the axioms Manchester syntax writes for a single axiom; anything else is refused.
- Its answers come from a model and can be wrong; check them against the ontology and the
  reasoner.
- Protégé 5.5.0 on macOS cannot reach the cloud models: its Java cannot check their certificates.
  Ollama on the same machine works.
- Plain http is refused except to your own machine or a server you marked as on your network.
- Token counts are estimates, a quarter of the characters.
