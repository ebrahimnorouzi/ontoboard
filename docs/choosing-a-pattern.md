<!--
  Written for: an ontology engineer deciding whether to adopt one of the 162 bundled patterns,
  and a reviewer asking what "checked" means here. Says what is measured and what is not.
-->

# Choosing a pattern

## Search for your question

**OntoBoard → Reuse → Pattern library…** has a search box: type the question you want to answer -
`working for which organization` - and it searches each pattern's name, description, category,
domain and competency questions. Every word must appear; case does not matter.

The grouping beside it:

| grouping | when it helps |
|---|---|
| **Suggested** | ranked against the ontology you have open - the default when one is |
| **By publisher** | who published the pattern |
| **By collection** | the ODP portal, BFO, MWO, NFDIcore or PMDco |
| **By category** | structural, behavioral, information, conceptual, temporal, spatial, observation |
| **By name** | when you know roughly what it is called |

**Suggested** ranks by terms your ontology shares with a pattern - the same IRIs, or the same
local names in another namespace (worth half) - and offers the five best with at least two shared
terms. OWL's, RDF's and SKOS's own terms do not count.

Under the search, **Publisher**, **Category** and **Domain** narrow the list. Each drop-down lists
its values with the number of patterns each would show under the search and the other two, and
**Show all** clears the three. By publisher, by collection and by category, the list is grouped:
a header names each group and says how many patterns it holds, while nothing is typed in the
search.

## Read the pattern's page

Each pattern's page has a **Should you use this one?** table: its size, the ontologies it imports
(**Brings in**), what a reasoner says about it, any duplicate in the library, and links to its
source and an archived copy.

In the plugin, the details under a pattern's name say where it was published, with a link to the
page and to an archived copy, the reference its publisher states, and its licence. Where the
publisher states no reference or no licence, they say that. `patterns/references.tsv` and
`patterns/licences.tsv` record where each was looked for.

## What the reasoner checked

HermiT reasons over every pattern and its worked example on each build; the result is in
`patterns/soundness.tsv`, quoted on each page and shown in red in the plugin's pattern library
before you import a flagged one. All 162 are consistent, with no unsatisfiable class, and the 160
with a worked example are consistent with it. `spatial-graph-adapter-sga` and `template-instance`
have none; the second declares no classes or properties.

**Not checked:** a pattern's imports are not resolved (101 of 162 declare some, and several
servers no longer answer), so a verdict covers what the pattern file itself says. Nothing judges
whether a pattern models your domain well - that is what its competency questions and example are
for.

## When a reasoner objects

No bundled pattern is flagged. Until 1.155.0 a reasoner objected to three:

- `roledependentnames` and `winstonpartwhole` were outside OWL 2 DL;
- `spatial-graph-adapter-sga` had two unsatisfiable classes, because two `rdfs:domain` axioms read
  as an intersection of disjoint classes.

OntoBoard curated each by the smallest change, and the pattern itself lists that change.

A pattern of your own can still be flagged:

- **outside OWL 2 DL:** borrow the terms and shape, or drop the axiom the page names in your own
  copy;
- **with unsatisfiable classes:** assert nothing into them.

Either way, tell the authors, and
[tell us](https://github.com/ebrahimnorouzi/ontoboard/issues/new?template=pattern-problem.yml). Every
pattern's page and the plugin's library have a *Report a problem with this pattern* link.

## Where the patterns come from

Most patterns come from `ontologydesignpatterns.org`, which no longer answers over HTTPS; every
page links an archived copy beside the citation.

- **47 carry the licence their publisher states:** those of PMDco, BFO 2020, NFDI-MatWerk and MWO,
  and seven that the portal lists. `patterns/licences.tsv` quotes each licence from where its
  publisher states it.
- **For the other 115 no licence was found:** the portal's own 84, as the portal names none, and
  31 that it lists for other publishers. They state no licence, and OntoBoard's Apache-2.0 licence
  does not cover them - see [NOTICE](https://github.com/ebrahimnorouzi/ontoboard/blob/main/NOTICE).

## Using one

**OntoBoard → Reuse → Pattern library…** hands the pattern to *Import terms…*, which writes the
term list, the module, the import and the catalog entry as ODK expects - see
[Working with ODK](odk-workflow.md). Your own patterns can sit beside the bundled ones
([Contributing a pattern](contributing-a-pattern.md)); to offer one for everybody,
[propose it](https://github.com/ebrahimnorouzi/ontoboard/issues/new?template=pattern-submission.yml).
