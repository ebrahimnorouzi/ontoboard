<!--
  Written for: the OntoBoard maintainer, keeping the plugin installable from Protégé's
  File > Check for plugins.
-->

# OntoBoard in Protégé's plugin installer

**OntoBoard's own list is in place.** People paste its address into Protégé's preferences once, and
then **File → Check for plugins…** installs OntoBoard and offers each later release. The steps for
them are in [Getting started](getting-started.md#install).

**Protégé's default list does not name OntoBoard yet.** Getting it there is the last section below.

Everything here was read from Protégé's own code (`protege-editor-core`, package
`org.protege.editor.core.update`) and from
[protegeproject/autoupdate](https://github.com/protegeproject/autoupdate).

## The three files

They are in `protege-plugin/update-info/protege-5/`, and are served from their raw addresses on `main`.

| File | What it is |
|---|---|
| `ontoboard.repository` | The list people paste into **Preferences → Plugins → Plugin registry**. It names OntoBoard's descriptor, then Protégé's default list, so Protégé's own plugins stay offered. |
| `update.properties` | OntoBoard's descriptor: its id, version, download and readme. |
| `readme.html` | What the installer shows beside OntoBoard in its list. |

The `update.properties` under `src/main/resources` cannot be served: it is a Maven template
(`version=${project.version}`). The served descriptor is literal.

## How Protégé finds plugins

- **The registry setting.** **Preferences → Plugins → Plugin registry** holds one address. Its
  default is
  `https://raw.githubusercontent.com/protegeproject/autoupdate/master/update-info/5.0.0/plugins.repository`,
  which Protégé 5.5.0 and 5.6.9 both read.
- **Lists and descriptors.** An address ending in `.repository` is read as a list: one address per
  line, and `//` starts a comment. Any other address is read as a descriptor. A list may name
  other lists, and an address already visited is skipped: that is how OntoBoard's list keeps the
  default one in.
- **When a plugin is offered.** When no bundle with its `id` is installed, or when the descriptor's
  `version` is higher than the installed one. A descriptor that cannot be parsed is skipped
  without a word: the plugin just does not appear.
- **Installing an update.**
    1. The installer renames the jar of the OntoBoard that is loaded to `<name>.old`.
    2. It writes the new one as `ontoboard-<version>.jar` in Protégé's `plugins` folder, or as
       `~/.Protege/plugins/ontoboard.jar` when it cannot write there.
    3. It deletes the `.old`.

    So an update never leaves two OntoBoards side by side, even after a hand install. It takes
    effect at the next start.
- **The readme.** It is fetched from its address and shown as HTML once it contains `<html`,
  whatever type the server gives. It is read in the platform's default charset, so `readme.html`
  writes `Prot&eacute;g&eacute;`, never the accented letters themselves.
- **What is never read.** The `Update-Url` manifest header the Protégé wiki mentions is never
  read by Protégé 5.

## The descriptor

Protégé reads seven keys and nothing else:

| Key | Required | Note |
|---|---|---|
| `id` | yes | `ontoboard`, the jar's `Bundle-SymbolicName` |
| `version` | yes | `MAJOR.MINOR.MICRO`, the jar's `Bundle-Version` |
| `download` | yes | the release's versioned jar, `ontoboard-<version>.jar` |
| `name` | no | the label in the plugin table |
| `readme` | no | must be a valid URL, or the whole descriptor is skipped |
| `license` | no | a URL |
| `author` | no | free text |

There is no field for a Protégé version range: the bundle's `Import-Package` (5.5.0 or newer) decides
that. The jar stays a GitHub release asset; never commit it to the repository.

## Every release

The release commit changes three lines:
- `version=` and `download=` in `update.properties`;
- the version in `readme.html`'s heading, with its release-notes link.

Until the release is published, `download` names a jar that does not exist yet. So the release is
published right after the merge, as the RUNBOOK does.

Check a release's descriptor against its jar:

```bash
d=protege-plugin/update-info/protege-5/update.properties
id=$(sed -n 's/^id=//p' "$d" | tr -d '\r')
version=$(sed -n 's/^version=//p' "$d" | tr -d '\r')
download=$(sed -n 's/^download=//p' "$d" | tr -d '\r')
curl --fail --location --silent --show-error "$download" --output /tmp/p.jar
unzip -p /tmp/p.jar META-INF/MANIFEST.MF | tr -d '\r' > /tmp/m
test "$(sed -n 's/^Bundle-SymbolicName: //p' /tmp/m | sed 's/;.*//' | head -1)" = "$id"
test "$(sed -n 's/^Bundle-Version: //p' /tmp/m | head -1)" = "$version"
```

## Getting into Protégé's default list

Not done yet. Open a pull request on `protegeproject/autoupdate` that adds two lines to
`update-info/5.0.0/plugins.repository`, just before `// OntoGraf`:

```
// OntoBoard
https://raw.githubusercontent.com/ebrahimnorouzi/ontoboard/main/protege-plugin/update-info/protege-5/update.properties
```

Nothing checks a change to that list automatically, and merges there are slow. Until then,
OntoBoard's own list and the GitHub release are the ways to get OntoBoard.
