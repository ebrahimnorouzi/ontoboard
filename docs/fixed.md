# What was fixed

The defects fixed in each release, newest first. Each release's notes on
[the releases page](https://github.com/ebrahimnorouzi/ontoboard/releases) say more.

## 1.160.0

- Protégé's *Exit* dropped a sheet's unsaved changes without a word: it asks only about ontologies. They are now kept aside while you edit, so a crash keeps them too, and the next time the sheets are opened OntoBoard offers them back (*Restore* or *Discard*).
- *Stop* on a project script ended the shell alone: `make`, ROBOT and Java went on in the background, still writing into the project, and the same happened when a script's time ran out. *Stop* now ends the programs the script started, on Windows also those Git's shell started, which Windows does not list under the script. Under Java 8 on Windows, which Protégé 5.5.0 runs on, only the script itself can be stopped, and the status line says so.
- When Protégé was closed during a release, ODK's container went on writing into the project, and the next start offered to put the files back while it still wrote. OntoBoard now looks first whether the container still runs and, while it does, offers *Stop it now* before anything is put back; quitting Protégé stops it.
- A release begun before the question about an unfinished release was answered wrote over that release's record, and the way back to the files as they were was lost. Such a release is now refused, and says which question to answer first.
- On Windows a release could stop while copying its products into `releases/<version>`, with the system's words alone, when a virus scanner held a file it had just seen. The copy is now tried again for a few seconds.
- Outside an ODK project, *Imported terms...* listed one import twice, once as imported whole and once as a list with nothing imported: the term list went into a folder only ODK projects have.
- A module imported from an ontology whose IRI ends in a word such as "ontology" or "core" was named by that word: NFDIcore's was `ontology_import.owl`.
- With a project open, *Open existing ODK project...* on a second copy of it in another folder seemed to open it: the copy's scripts were listed while the window went on showing the first. The copy is now refused before anything is read.
- After DOSDP patterns were turned on, *Update project files...* asked for the project to be closed and opened again without saving.
- When an annotation was kept for every import and the project's files could not be brought in line just then, the import was refreshed by the old Makefile, and the note said the other imports would keep the annotation "from their next refresh". The refresh now waits, and the note says so.
- Keeping an annotation for every import wrote a list spread over several lines of the project's configuration onto one line, and its comments were lost; a key left empty was refused as "not a list".
- Saving a project script that held one CRLF line made every line CRLF, so git showed the whole script as changed.
- The first build of a new sheet into a graph without a record recorded the new sheet alone, so the sheets beside it lost their claim to what they had built.
- *Project scripts*' output could be 69 pixels high when the window was made smaller before it was first drawn, as macOS does.
- On Linux the question about a release that did not finish could open in the screen's corner, away from Protégé's window.
- Claude's answers were cut at the stored *Max answer length*, because Claude's thinking counted toward it.
- An answer cut in the middle of a name it asked for offered that cut name to add.
- *What next?* told the model that the sheets had no findings until the Sheets tab had been shown once.
- Asked *What next?* about a question with no test, the model declined to guess a term's name and asked for nothing, so there was nothing to add and ask again.
- A sheet card could give a new row a label another row has already: asked for rows like one row, the model was shown that row alone. Such a card is now refused, naming where the label is, and *Ask the assistant for rows like this* sends the labels the sheet's rows have already.
- On an inconsistent ontology, every card's check said only "the ontology is still inconsistent", whatever the change would do.
- A test card whose second class the model wrote as "second class:" could not be applied.
- A test card's *Undo* removed a file that had held the same test before the card.
- A hand-written test that names an IRI which is no term of the ontology, such as the ontology's own, stayed "not answered: its test names terms the ontology does not have" for good.
- *What next?* could stay at "Working out what comes next…" for good, after an error or a test whose query never ended. A project test now gets 30 seconds.
- *What next?* said "Nothing waits" when it had not been able to read git or the questions.
- The guide's *Say what it is for* could keep Protégé from answering while git listed the releases.
- *History* showed an accepted test as "no axioms to check", did not look for an accepted sheet change in its sheet, and called the working copy "First release" when no release could be read.
- *Stop* on *Explain the reasoner problem*, *Why is this unsatisfiable?*, *Explain*, *Transform* and *Why is this inferred?* only gave up waiting: the reasoner went on in the background, with no limit.
- A build that emptied a class listed the axioms of the cause in no order, so the one added a moment before was one line of several. What was added since the last save is now named first.
- *Add to assistant context* on a board went to the column placed last, which could be the Sheets tab's.
- The Sheets tab said "Asked the assistant" as soon as a question was handed over, also when it only waited in the box.
- After the Sheets tab's *Undo* of a card's change, the column still said the change was made.
- A sheet card could not name a column headed `rdfs:label`: it was refused with "no column headed rdfs".
- A sheet whose headings alone filled the *Rows of* chip sent its first row as "...".
- An accepted step card read "Accepted ✓" also when its form was then cancelled. It reads "Ran".
- A task's question edited before it was sent was recorded as the person's own words.
- Every save asked every test of the project again.
- On *Cards*, an imported term's box inside a frame was nearly white, and a rounded box had a square selection.
- A numbered project opened without an ID range of yours said its new classes are "numbered from your ID range".
- *Find terms*, *Imports graph* and *Project scripts* could reach under the taskbar.
- In *Settings → Tasks*, *Discard* and *Reset* were enabled with nothing typed.
- *Find terms* cut its labels at the column's edge and ran a definition on one line wider than its pane; *Create relation* cut its rows in the middle of a word; *Imports graph* cut every term's IRI; on Linux the pattern library's list scrolled sideways.
- Selecting a term showed its lines in the assistant's column from the last line, the first ones scrolled out of sight, and every edit scrolled them back there. They now start at the first line, and an edit leaves them where you scrolled to.
- When the assistant asked to see more terms, the button that adds them and asks again ran past the edge of a narrow assistant column, so not every term it would add and send could be read. Its words now wrap at the column's width, and the lines naming the terms it leaves out start under it, at the left edge.
- When a card's check by the reasoner came after the answer, the assistant's conversation stayed where it was, and the newest card's *Accept* and *Reject* went out of sight under the check's words. While you are at its end, the conversation now stays there; a selection you drag past its edge still scrolls it.
- Under *Remember the key on this computer*, Settings said the key was stored, and how to erase it, also while the box was unticked and nothing was kept. Unticked, it now says where a tick would keep the key.

## 1.159.0

- On a Mac, a two-finger scroll on a trackpad or a Magic Mouse zoomed the board in and out: every small step of the scroll, and its momentum, zoomed. Two fingers now move the board, and a pinch, Cmd or Ctrl + scroll, or a mouse wheel zooms; *Board settings → Your pointing device* can say which you use.
- A zoom slid the board sideways when its terms reached above or to the left of where the board began.
- The keyboard shortcuts' *OK* lay below the bottom of a 720-pixel screen.
- After *Arrange*, the board's status line was cut, and "The 61 terms inside frames stay where they are" showed only in its tooltip: *Hierarchical* and *Circle* looked as if they did nothing.
- A class expression's or a literal's box took one of the five namespace colours, so that real namespaces came to share one sooner, and the key and *Board settings* listed such boxes as namespaces.
- Both OntoBoard tabs took their shipped arrangement again at every start: a divider moved or a view closed lasted one session.
- *Start here: the guide...* read the project when it opened - git for the release tags and a walk over the ontology, twice - and again whenever it got the focus back, and Protégé did not answer meanwhile. Its steps now show at once, and the ticks follow.
- Under every answer of the assistant, a term that is both a class and an individual, such as four of PMDco's units of measurement, was drawn dashed, as if the answer changed it.
- *Edit → Redo* of an accepted answer brought its classes back beside their parents, not where they had been, and a board that arranges itself was laid out again around them.
- After a press that opened a dialog or a menu, an answer was not drawn on the board until the mouse next moved over it.
- A subclass the assistant proposed under a class in a pattern's frame was drawn below the whole frame, far from its parent.
- An answer that came while no board was open was drawn only after *Show on the board*. With boards in two tabs, the older one kept a preview that no longer changed, and closing the newer left none.
- After an answer's classes were accepted, the status line still said "Showing all 85 terms" of a board of 88, and a label put on a line during the preview jumped back at the next save.
- Asking about a release's refusal after a failed build sent the build's failure with it, and with every later question.
- With Assistant columns in two tabs, a result's question went to the one placed last, and closing either column took both away.
- An ontology removed and its file opened again got the removed one's conversation, whose *Accept* changed the removed ontology.
- After *Accept all*, when one listener failed, the later cards stayed open, and a second *Accept all* could write their changes again.
- Closing a result that was asked about waited until every result opened after it was closed too.
- An answer cut at the model's length limit stopped mid-sentence, and nothing said so; a model that declined to answer was not said either.
- A narrow column cut a long card title with no way to read it whole; it now shows on hover.
- The connection form saved the model chosen before when *Save* was pressed with the cursor still in the *Model* box.
- A stop pressed before the connection was made was lost: a download, a model request or an import went on waiting, for up to its whole timeout.
- *History* of a project opened from GitHub said "No releases yet" for a project with 23, when git refused the clone because another account owns it, as one made by Protégé run as administrator is. It now says why, and gives git's own `safe.directory` line to copy; *Open from GitHub...*'s pull, the git view, *Release* and *Pull request* say so too, where they spoke of local commits or "git status failed (exit 128)".
- A release check or *History* that was stopped, or ran out of time, left reasoners running in the background without a word. Every reasoner it made is now stopped, and one that does not stop is named.
- *History*'s status line was cut at the window's edge, after HermiT's "did not finish".
- *Imports graph* named an edit file with no IRI `urn:ontoboard:anonymous:<n>` instead of by its file, and drew that file's own imports a level too high, with no line to them.
- *Imports graph* opened on two and a half of PMDco's seven imports, without the project's own box.
- A new term's identifier was checked against each release's file by a git process of its own; on a busy machine one took 4 to 17 seconds to start.
- A build that emptied a class named only the class's own parents, never the axiom that emptied it, such as a parent accepted a moment before.
- After turning DOSDP patterns on, *Update project files...* said `src/patterns/definitions.owl` was empty, though the cause was the IRI that ODK's file calls itself; it now names both IRIs and what to do. On Protégé 5.5.0's Java it named the file `src/ontology/../patterns/definitions.owl`.
- *Check requirements* and *Build* said there was no POSIX shell where `/bin/sh` is dash, as on Debian and Ubuntu.
- The pattern library's details of 125 of the 162 patterns were wider than their pane, which scrolled sideways, and on Linux were cut off; a row's grey second line was hard to read on the selection's blue.
- *Find terms* kept the source it showed last in memory after its window closed. Its window's X only hid it, and a load still running went on.
- The sheet editor's status line was cut short, and after *Declare* it went on saying "save it, File > Save" once the ontology was saved.
- Above 500 boxes, the sheets' graph drew a sheet other than the one whose tab was shown.
- A suggestion list with a line wider than its window hid its last entry under the bar across.

## 1.158.0

- *History* kept Protégé from answering while it looked for a project's releases, and its table stayed empty until the last of them was read.
- *History* reasoned over the working copy, for up to three minutes, before it showed a single release, and could not be stopped: closing its window did not end it.
- In a project whose edit file has no ontology IRI, as ODK allows, *History* left out every release published under another file name: 13 of PMDco's 23.
- *History* left out releases tagged with a capital or a point, such as `V2.0.1` and `v.2.0.2`.
- *History* said nothing of the version tags it found no release in, or of a git that did not answer.
- With *History* open twice, the first window showed the second one's releases, and its buttons acted on the second one's choice.
- *Imports graph* drew a dashed line between every two imports that share a term, 206 of them in PMDco, and nothing said what the numbers on them meant.
- *Imports graph* counted a project's own components as imports that share terms with the modules they use.
- *Imports graph* said that two imports word a shared term differently when only a third one's copy did.
- In an ODK project, a class made on the board could get the number a sheet had given to a term in a component, and the two became one.
- Outside an ODK project, a class made on the board whose name gives an existing class's identifier, such as "thin/base" beside "thin base", was written into that class.

## 1.157.0

- After *Arrange* with *Hierarchical* or *Circle*, no line was routed: lines ran through boxes, and labels lay away from their lines.
- Terms imported from BFO 2020 into an ODK project lost their definitions, which BFO writes as `skos:definition`, though *Find terms in another ontology* had shown them.
- Loading a second ontology in *Find terms in another ontology* emptied the list of terms chosen from the first.
- Each key typed in the search of *Find terms in another ontology* kept Protégé from answering for about five seconds on ChEBI lite.
- A sheet's `I` column whose heading named a property by a label nobody has, or with a prefix nobody declares, was left out of the build without a word.
- A sheet's column whose heading named its property by a label two properties share was built with one of them, without a word.
- The label of a loop on a box with no side free, such as "∀ continuant part of" on continuant, lay across the box's edge.
- In *Board settings*, the outline given to a kind of box never showed: its namespace's colour was drawn over it.
- A class that can have no instances was filled pale red in the *Legend*, but not on the board.
- The *Legend* listed namespaces with nothing on the board, which an exported picture's key left out.
- Closing Protégé during a release left the files its run had changed, and the next start said nothing of them.
- A sheet deleted from its folder, or moved to another, left what it had built in the graph, and an axiom it shared with another sheet could never go.
- In a graph built before 1.156.0, a sheet left out of the first build had no claim, so an axiom it stated went when another sheet dropped it.
- A class chosen from beyond the board in *Relate to another term* stayed on the board when no relation was made.
- In the ODK form of *Import terms from a list*, *Annotations to keep* did nothing for an import of ODK's default kind.
- For an ontology too large for Protégé's memory, *Find terms in another ontology* gave only Java's out-of-memory message.
- In the sheet editor, a column's heading and template string were edited as its cells are, some with a list of names, and the list of template forms never showed.
- In a sheet's cell, completion showed two terms with one label as two identical lines.
- *Run a project script* kept Protégé from answering while it looked for where the script could run.
- On Debian and Ubuntu, *Run a project script* never offered to run an `sh` script on the machine itself: their `/bin/sh` has no `--version`.
- The tooltip of *Pattern library* said 159 patterns; the library held 162.
- The pattern library named two redirect services, w3id.org and purl.org, as the publishers of six projects.
- The documentation site's pattern pages drew BFO's anonymous classes as boxes named by blank nodes, with nodes and labels lying on each other.

## 1.156.0

- In *Run self-test*, the tab's row said that opening or closing it threw a `NoClassDefFoundError`, and nothing a participant could act on.
- Boxes seemed to disappear under the board's hover tooltip, a pale box that, for an imported term, was one line about 690 pixels wide.
- A participant copied BFO 2020's address by hand, though *Find terms in another ontology* offered it first, behind a small arrow, in a box that completed nothing.
- *Remove entry* on a list's last item in the project configuration also deleted the line after the list.
- A release whose version IRI has no file part gave every import module it refreshed that same version IRI.
- A release that stopped left whatever its run had rewritten, and said nothing of it.
- When published terms were gone, the release's refusal named the first "among them" and left the rest as lines of the log.
- *Refresh the imports first* was ticked on every release.
- *Generate IRIs* put a whole identifier that ends in no number in front of every identifier made from a timestamp, a UUID or a label.
- *Import terms from a list* let an ODK filter or minimal module be declared without base IRIs, and it came out empty.
- *Check imports* said "All 7 imports resolved" with an empty module among them, and *Update project files* showed Protégé's "Could not load imported ontology".
- *History* said 277 logical axioms for pizza 1.1.0 and its `RELEASE.md` 273.
- *Import terms from a list* gave no warning when a module made classes equal, as UO's BOT module of gram makes 35 pairs; only *Release* said so.
- Each module extracted from an ontology open in Protégé left Protégé holding an anonymous copy of that ontology.
- NFDIcore's process pattern gave eight BFO classes a second definition in the release, and no check said so.
- A release's `RELEASE.md` counted 12 quality warnings where *Quality report*, a minute before, listed 9.
- After *Rename IRIs*, a sheet that named the old identifier brought the old term back the next time it was built.
- Sentences that count read wrong for one or for many, such as "1 sheets" in the sheet editor, *Check sheets* and *Build from sheets*.
- On Protégé 5.6 the first *New subclass* under IAO's document kept Protégé from answering.
- The board's first arrangement after a change asked a website for an imported pattern's own imports, on the Swing thread.
- A new term made during the background reading of the releases read them all again on the Swing thread.
- *New subclass*, *ID ranges* and *Rename IRIs* explained readable names with "'boiled egg' becomes BoiledEgg" in every project, the pizza too.
- *Build from sheets* opened a dialog titled "Template", the item's old name.
- ROBOT called every sheet row it complained about "row 3", beside OntoBoard's "row 7".
- A wider font or a narrower board cut the empty board's sentences, and its card was squeezed shorter than it needed.
- *Choose target* and *Create relation* listed two terms with one label as one line.
- *Relate to another term* opened with its first class chosen, so OK without a choice related the term to whatever came first in the alphabet.
- *Set parent or type* had its first item picked before anybody chose.
- *Relate to another term* on a board with one class refused with "Add another class to the canvas first".
- *Create relation* chose the first property in the alphabet, so OK without a look related the two terms by it.
- *History* and *Compare releases* reasoned the working copy with ELK whatever the project said, so a parent only HermiT infers showed as a move.
- *History* and *Compare releases* kept silent when the working copy could not be reasoned.
- A project's board settings were gone for everybody at the next commit after a teammate on OntoBoard 1.154.0 wrote the board's file.
- *Quality report* in a release file's window used ROBOT's built-in profile and `fail_on`, and judged BFO's and PROV's terms beside the project's own.
- In a base release file's window, *Quality report* named what an import brings by IRI, not by label.
- Twelve library patterns showed competency questions where their description belongs, and ten showed them again under "Answers:".
- The ODK form of *Import terms from a list* accepted `use_base`, `use_gzipped` and `make_base` together, an import ODK v1.6.1 cannot build.
- In a small window the open Overview could partly cover a term the board brought into view, such as one end of a new relation.
- *History* opened the browser on any click in a version's cell, and twice on a double-click.
- For a release whose files GitHub keeps, *History* opened the tag's tree, which holds none of them.
- Choosing how new terms are named rewrote a configuration with mixed line endings all CRLF, changing every line for git.
- In the sheet editor, undoing an edit to a template string kept the column's editor the edit had bound, such as a list of names.
- Undoing *Add column* emptied the heading's cell but kept the sheet a column wider.
- *Rename IRIs* counted every IRI only the header uses as renamed: renaming one term of the pizza ontology said "Would rename 17 terms".
- A run stopped after 19 seconds said "Did not finish (0 ms)".
- *Export image* at 50 % zoom gave a picture with half the board missing.
- Under *Show only this*, an exported image kept the frames whose terms were hidden.
- The column "Used by you" in *Imported terms* did not say what it counted, and a 0 read as a term nobody needs.
- Opening a project whose ID ranges name only other editors, Protégé asked which range was yours, offering ranges the board does not number from.
- The sheet editor counted 49 findings on the pizza-bfo graph for its undeclared prefix `kg:`, and said to declare it by hand in Protégé.
- *SPARQL* answered from what is asserted only, so asking the pizza-bfo graph for every object found nothing.
- A label corrected in a sheet gave the term a second label when built again, and nothing told which the sheet had built.
- On a Mac, coming back to Protégé from another window selected everything in the board's *Find* box, so the next key typed replaced what it said.
- A line could still run through the arrowhead of another class's subclass line, as "concretizes" did on five patterns imported together, drawn on a Mac.
- On a Mac, two lines of the basicplan pattern's board ran on top of each other for 30px.

## 1.155.0

- An inconsistent ontology was released: ODK checks with ELK, which does not read inverse properties.
- A release file opened in Protégé could be edited as if it were the edit file.
- Measure counted nfdicore without the modules Protégé had left out.
- Protégé left out an import whose file calls itself by another name, and nothing said so.
- History stopped at a release whose `owl:deprecated` is no boolean, and found 7 of nfdicore's 13 releases.
- A new project had ODK's placeholder root node.
- A release script with Windows line endings was refused in ODK's container.
- Files ROBOT wrote on OntoBoard's engine ended with another OWL API line than ODK's image writes.
- How a Makefile differs from ODK's was said before each call of make.
- A dated release could be given a date after today.
- A release tag lost its record's headings.
- A line on a board could be left unrouted, and a label in words took two lines.
- *Show unused properties* drew OWL's top data property.
- The board's panels did not fit Protégé's window at 1024×768.
- A term imported into nfdicore went into its BFO module.
- The refusal for an editor without an ID range opened wider than the window.
- The quality report said "Finished (0 ms)" after seconds of work.
- After a build rebuilt nfdicore's modules, 8 of its 10 imports were left out until the project was opened again.
- *Imported terms* listed 196 terms for a component that holds 7, and the board drew what its modules bring along.
- Opening a project that was open said "Project opened".
- History said 27 of nfdicore's classes had moved that nobody moved, and 2 definitions had changed that differ in line endings only.
- *Compare releases* said 356 terms were removed from what was open.
- The Release form said a project's own script runs in ODK's container with the container switched off.
- A form's field names were cut at their last letter.
- After a release, the notice of the imports put in named one of eight.
- A property of a release's header read as a term added.
- A release refused for an import's terms said to deprecate them.
- An ODK project's release was refused, without a question, when the reasoner did not finish.
- An ontology in no project was released as consistent with its imports while an import had not loaded.
- A release that did not happen left the project's release script naming a version nobody released.
- The record of a release made by the project's own script did not say that the script chose its reasoner.
- A make line the engine cannot run passed the release script's check, and the script stopped after its earlier lines had written.
- Of two projects whose imports were put in within one wait, one was not told of.
- Two properties, each the other's sub-property, were missing from the board's Properties panel.
- The curated *Eventprocessing* pattern lost its alignment to SSN.
- A second release on a day that had its dated release was refused without saying how to release.
- Why the reasoner stopped a release was shown with markdown's asterisks around it.
- A quality report's row, clicked on a tab without the board, changed nothing to be seen.
- Each window closed logged three errors naming OntoBoard.
- Protégé asked which ID range was yours after every pattern imported into a new project.
- Protégé froze when a sheet's heading was committed, or a column added.
- Every new sheet got the same three example identifiers.
- A number that a release made by ODK alone had carried could be given to a new term: ODK v1.6.1 keeps the release's files on GitHub, out of git.
- A line could run through the arrowhead of a subclass line joining two frames.

## 1.154.0

- A carried-over 1.135 project's releases said two versions.
- A new project's GitHub links named no owner.
- A new project's pages did not publish on a new GitHub repository, and nothing said why.
- A term list taken from a file of this machine committed the file's path.
- A Makefile edited by hand ran in ODK's container without a word.
- A release went on when it could not be compared with the last one.
- A new property's name was not checked.
- Two guards had never met the mistake they guard against.
- A project that edits in OBO, Turtle or functional syntax was not taken for a project.
- A second dated release on the same day replaced the first without asking.
- Protégé went on asking for an ID range the board had claimed.
- On Protégé 5.5.0 the engine could not read an import whose address moves from http to https (the address itself).
- ROBOT's JSON came out with Windows line ends.
- An OBO file the engine read stayed open on Protégé 5.5.0 under Windows.
- Build's form was slow to come, and nothing showed it was coming.
- Five small ones from 1.153.0's own list.
- *Build...* offered ODK's `update_repo`, which stops after a clean.

## 1.153.0

- A project OntoBoard made was not an ODK project.
- Stop did not stop a build in ODK's container.
- The assistant's Explain the reasoner problem ran no reasoner when none was chosen.
- Cleaning went through a link and emptied what it led to.
- A release's commit could take in more than the release.
- A release that failed said less than a build that failed.
- A configuration change said how many files it wrote, not which.
- A release script that was not UTF-8 came back damaged.
- Three smaller ones from the same review.
- A failed build was blamed on the quality report.
- Two dialogs of the board were wider than the screen.
- The Requirements window cut its rows off.
- Turning an ontology into a repository said a file it imports could not be loaded.
- A release "removed" an annotation property its header no longer used.
- `CHANGES.md` listed a release's terms in another order each time.
- An earlier version given in OWL/XML was recorded with `<Ontology>` for `<owl:Ontology>`.

## 1.135.2

- Zoomed out, a relation's label lay on the line beside it.
- A defined class stood apart from its superclass, at the bottom of the board.
- A board saved by 1.135.0 kept its patterns' empty frames, and they pushed the outline away.
- On a busy machine routing gave up lines a quiet one routes.
- A competency question about a class deep in an imported ontology was answered before anything was drawn.
- Check sheets took a comment for a name, and Template... counted names Check sheets did not list.
- A date written `2026-01-15^^xsd:date` in a column `AT dcterms:date^^xsd:date` went into the graph as text.
- Find terms searched one label of each term.
- Find terms named PMDco's module "co" and did not offer PMDco.

## 1.135.1

- A property stood apart from the classes it describes.
- On Windows the board drew its logic symbols as empty boxes.
- On Windows the empty board's help lines could hardly be read.
- A selected term's domains, ranges and disjointness cut straight across the board.
- A property that is its own sub-property drew an is-a loop on its box.
- The line between two inverse properties left their frame.
- A property's description could not find its lines on the board.
- Changing the board's arrangement emptied the patterns' frames.
- A long data value lay on the next column of individuals.
- A sticky note resized by its handles went back to its old size.
- Taking a term out of an import broke the next build.
- A class that could have no members sent everybody to *Edit > Undo*.
- The build's result misled in three ways.
- *Find* skipped the match it had shown, and its counts went stale.
- The relation dialog said the same thing whatever property was chosen.
- The status line said "Saved." after an Undo.
- *New ODK project*'s refusal squeezed its fields to a few pixels.
- A new project's own pages described releases it does not make.
- An import undone left traces that changed what came next.
- *Airline* and *Airline (OWL)* were named after a path on a disk.
- A datatype stood alone in a corner of the board.
- Adding a subclass rearranged the frame.
- A class found and added landed far from its superclass.
- Frames appeared for patterns nobody imported.
- An import taken back with *Edit > Undo* still looked imported.
- Releases carried two labels and two definitions for some IAO and RO terms.
- Ethnicgroup's properties had a path on the harvesting machine for their IRIs.
- The first new term of a session read every release on the Swing thread.
- A line ran through an is-a arrowhead, and a label sat on a frame's border.
- *Collection Entity Pattern* was called "same as collection".
- The mark of a defined class read as an equals sign.
- ELK missed a class made unsatisfiable through an inverse property, and nothing said so.
- A pattern without labels failed every later build.
- On macOS and Linux the board's right-click menu never opened.
- Extending an imported pattern stopped at its first relation.
- Boxes overlapped after a pattern import.
- One imported term drew eighty.
- New ODK project said the board was open when it was not.
- *Show labels instead of IRIs* in the quality report did nothing.
- A second pattern's frame looked like the whole pattern while its main class stood elsewhere.
- A superclass was drawn below its own subclass.
- Dragging the board inside a frame moved the frame.
- Hand-made arrangements could be thrown away by the next new class.
- The board's frames jumped when a class was added.
- Lines ran on top of each other and labels sat on other lines.
- Importing again from a source already imported left Protégé holding a detached module.
- *Save and build* raised a false "changed outside of Protégé".
- A test on a deleted class failed the build for ever.
- *Definition…* deleted a term's other definitions.
- Release notes, identifiers and term lists.
- The `test` build reasoned without the imports.
- *Open existing ODK project...* said "Project opened" when it was not.
- Smaller dialog defects.
- Smaller board defects.

## 1.134.2

- A project that passed *Build...* in Protégé failed its QC workflow on GitHub.

## 1.134.1

- A sheet narrower than the window was cut off part of the way across.

## 1.134.0

- The sheet editor said "No templates yet" over nine templates one folder away.
- Every row of a sheet failed with "could not interpret" and nothing said why.
- Every row of a built graph "names 2 different things".
- *ID ranges...* offered a block under a name nothing mints with.
- *Template...* recorded the participant as the author of other people's terms.
- *Release...* proposed 0.1.1 over a published 1.0.0, and would have released it.
- "Record who edits terms..." offered FOLLOW_THE_ONTOLOGY, ALWAYS and NEVER.
- Documentation that worked read as a failure.

## 1.118.0

- A sheet's editable template rows were laid out at 0 x 0.
- The columns whose template string says the most were the ones it clipped.
- *Generate IRIs...* said 0 both when there was nothing to do and when it found no ID column.

## 1.117.0

- A new row in a sheet lost the padding of the identifiers around it.
- A view config with one view at its root silently cost the tab.
- The project wizard suggested leaving *Base IRI* empty, which mints terms under a namespace you do not own.

## 1.110.0

- Every non-ASCII character in a spreadsheet was corrupted on the way in.

## 1.108.0

- A label column with a language tag produced no label at all.

## 1.107.0

- A rename pasted from a spreadsheet used to build an IRI with a tab in it.

## 1.106.0

- One bad cell used to discard a whole ROBOT template.

## 1.75.0

- The property arrows were not missing, they were unread.
- A false green, and a convention that had stopped working.

## 1.74.0

- The canvas crashed in 1.73.0.
- Opening the canvas with no ontology open crashed it.

## 1.73.0

- An inferred edge could not be asked why it is there.
- What a plain drag does was undecided; it is a mode now.
- A node being dragged did not say what it lines up with.

## 1.71.0

- Docker was required for things OntoBoard can do itself.

## 1.70.0

- The ODK build did not run, and the advice 1.69.0 added never appeared.

## 1.69.0

- Three things reported from using it.

## 1.67.0

- The Collaborate button was not on the screen, and the status line erased its own warnings.

## 1.66.0

- Five gesture defects, one of which broke the canvas's central invariant.

## 1.65.0

- The stylesheet named a font that was never used, and the legend described a board that was never drawn.

## 1.64.0

- Arrange drew the class hierarchy upside down.

## 1.63.0

- Presence made a live session look emptier than it was.

## 1.62.0

- Nothing the board owned could be undone.

## 1.61.0

- An imported term could not be put on the board, and the attempt left no trace.

## 1.60.0

- An edge could not be drawn, and the docs said otherwise.

## 1.59.0

- Expanding a term's neighbours made the diagram worse.

## 1.58.0

- A term on the board could not be found by name, and the zoom had no readout and no way home.

## 1.57.0

- Nothing checked that the OntoBoard tab opens and its views construct inside both Protégés.

## 1.56.0

- A term's editorial note could not be read or written on the canvas.

## 1.52.0

- The canvas lost work in two ways that no test could catch.

## 1.51.0

- A live session did not belong to one ontology.

## 1.50.0

- Live collaboration did not work at all, though its tests passed.

## 1.49.0

- Reason did not preview what the build will write.

## 1.25.0

- The bundle-resource barrier.

## Earlier

- Operations were compared with the report only, not with the real command line.
- Live mode cannot carry every axiom, and the number is measured.
- ROBOT cannot write `.xlsx` output from inside the bundle.
- Renaming a term used to delete its labels in every other language.
