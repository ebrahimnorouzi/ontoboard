<!--
  Written for: somebody with lists of things - places, people, events - in spreadsheets, who wants
  them as data that uses their ontology, without writing RDF.
-->

# From spreadsheets to a knowledge graph

An ontology says what kinds of things there are; a **knowledge graph** is the things themselves -
this pizzeria, that baker - described with the ontology's terms. OntoBoard builds one from
spreadsheets, inside Protégé.

## Keep the data apart from the ontology

Put the graph in a file of its own that **imports** the ontology release it is made for, with a
`catalog-v001.xml` beside it that maps that address to the release file on disk:

```turtle
<https://example.org/pizzeria/data.owl> a owl:Ontology ;
    owl:imports <https://example.org/pizza/1.0.0> .
```

```xml
<uri name="https://example.org/pizza/1.0.0" uri="../releases/1.0.0/pizza.owl"/>
```

## 1. One sheet per kind of thing

Each sheet is a ROBOT template: your headings, then a row saying what each column is, then one row
per thing.

| ID | Type | Name | Located in |
|---|---|---|---|
| `ID` | `TYPE` | `AL rdfs:label@en` | `I ex:locatedIn` |
| `ex:P_0000101` | pizzeria | Pizzeria Da Luigi | Karlsruhe |

- `TYPE` names the row's class by its label; `I <property>` relates it to another row, by label or
  ID - sheets of one folder may name each other's rows.
- **The IDs' prefix must be declared in the graph file**, or every row fails with *could not
  interpret*. When the sheets use one the graph lacks, *Knowledge graph → Edit sheets* shows
  **Declare kg: as ...** beside its findings: it asks, declares the prefix and checks the sheets
  again; *File → Save* keeps it. *Active ontology → Ontology Prefixes* does the same.
- `AL rdfs:label@en` names the row (`A rdfs:label@en` does not).
- **Type dates and numbers in the cell** - `2026-11-01T18:00:00^^xsd:dateTime` - or in the column,
  `AT dcterms:date^^xsd:date`, not both.

*Knowledge graph → Build from sheets...* → *Write me a template to start from* writes a sheet to copy.

## 2. Give every row an identifier

Leave the ID blank on new rows. *Knowledge graph → Edit sheets* opens the project's sheets; select a
sheet and press **Generate IRIs...** - from your ID range, continuing the numbering, a timestamp,
a UUID or the label. It never reuses an identifier. **Save** writes the files. Changes not saved
when Protégé closes are kept aside, and the next time the sheets open you can restore them.

## 3. Check the sheets

*Knowledge graph → Check sheets...* lists, cell by cell, names that point at nothing or at two
things, leftover placeholders, stray whitespace and curly quotes, with the correction where it is
obvious. Nothing is changed; the sheet editor marks the same problems as you type.

## 4. Build the graph

Open the graph file in Protégé, save the sheets, then *Knowledge graph → Build from sheets...*, choose a
sheet and *Add every sheet in its folder*: the sheets are read together, and *Edit → Undo* removes
the lot. A row that cannot be read is listed with its sheet, row and column; run *Check it, change
nothing* first. *File → Save* keeps the result.

**Building a sheet again replaces what it built before.** A label corrected in the sheet replaces
the old one; a row deleted takes its axioms with it; a row whose ID changed is taken out and added
again. What would be taken away is shown first, each with the row it is about, and nothing changes
before you agree; *Edit → Undo* takes the whole build back, and the next build takes away again
what that build took away - as it does after the graph was closed unsaved - unless a sheet says it
once more. What another sheet still says, what was changed by hand, and what a row with a problem
had built stay as they are. A sheet that is gone - deleted, or moved to another folder - keeps
what it built until *Add every sheet in its folder* is run: it offers to take away what only that
sheet built, under its own heading. A build of one sheet leaves it, and says so.

For this, each build keeps a record beside the graph of what each sheet added,
`<graph file>.ontoboard-built.json`: commit it with the project. A graph built before OntoBoard
1.156.0 has none, and its first build asks whether what the sheets produce, which the graph
already has, is theirs. If they are, it reads every sheet in the folder for the record, so that an
axiom two sheets say stays while either still says it, and builds only the sheets asked for.

## 5. Ask it

- *Reasoner → HermiT → Start reasoner*: whether the graph is consistent, and what each thing turns
  out to be - a pizza with a hot topping is a *spicy pizza* where the ontology defines one.
- *Check and test → SPARQL...*: questions, such as which pizzas each pizzeria baked on a day.
  With *Ask about: What is asserted and what the reasoner concludes* it answers from the reasoner's
  conclusions as well: asked for every object, it finds the ovens and the pizzas, which are objects
  through their classes.

## 6. Version it

Give the graph a version IRI - `https://example.org/pizzeria/data/1.1.0` - and keep each release;
it imports the ontology release it was made for, so a reader knows which ontology its data means.
