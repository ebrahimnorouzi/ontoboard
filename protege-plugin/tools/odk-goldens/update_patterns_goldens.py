"""What ODK's own make does for update_patterns: the DOSDP patterns a project lists in
src/patterns/dosdp-patterns/external.txt, fetched with wget into tmp/dosdp and copied beside the
project's own (OntoBoard 1.156.0, E7).

The project is ODK's own test project with patterns, as equivalence/dosdp/project holds it, with
EXTERNAL as its external.txt. A server on the container's own loopback serves the files of the
first run, then those of the second - locatedIn.yaml changed upstream between them - so the wget
is ODK's own, the container has no network (--network none) and nothing is downloaded, and the
second run meets the first one's files (--backups=1).

    equivalence/update_patterns/external.txt              the list the project has
    equivalence/update_patterns/served-<n>/<path>          what the server served for run n
    equivalence/update_patterns/after-<n>/dosdp-patterns/  src/patterns/dosdp-patterns after run n
    equivalence/update_patterns/after-<n>/tmp-dosdp/       src/ontology/tmp/dosdp after run n
    equivalence/update_patterns/run-<n>.txt                what make printed in run n, wget's lines
                                                           among it, and its exit status last

Used by generate.py (stage `update-patterns`); see README.md.
"""
import os
import shutil

import odkimage

#: The list, as a project writes it: one address a line. The server's port is the container's.
EXTERNAL = (b"http://127.0.0.1:8000/locatedIn.yaml\n"
            b"http://127.0.0.1:8000/more/partOf.yaml\n")

DRIVER = r"""#!/bin/sh
# ODK's update_patterns, twice, on a copy of the project: the server serves run 1's files, then
# run 2's.
cp -r /work/in/project /tmp/ptt || exit 1
cp /work/in/external.txt /tmp/ptt/src/patterns/dosdp-patterns/external.txt
mkdir -p /tmp/served && cp -r /work/in/served-1/. /tmp/served/
(cd /tmp/served && python3 -m http.server 8000 --bind 127.0.0.1 > /dev/null 2>&1 &)
sleep 3
cd /tmp/ptt/src/ontology
for run in 1 2; do
  if [ "$run" = 2 ]; then cp -r /work/in/served-2/. /tmp/served/; fi
  make update_patterns > /work/out/run-$run.txt 2>&1
  echo "status $?" >> /work/out/run-$run.txt
  mkdir -p /work/out/after-$run
  cp -r ../patterns/dosdp-patterns /work/out/after-$run/dosdp-patterns
  if [ -d tmp/dosdp ]; then cp -r tmp/dosdp /work/out/after-$run/tmp-dosdp; fi
done
echo "ODK_VERSION=$ODK_VERSION" > /work/out/versions.txt
wget --version | head -1 >> /work/out/versions.txt
"""


def read(path):
    with open(path, "rb") as handle:
        return handle.read()


def served(resources):
    """What the server serves in each run: {run: {path: bytes}}."""
    located = read(os.path.join(resources, "equivalence", "dosdp", "overlay", "src", "patterns",
                                "dosdp-patterns", "locatedIn.yaml"))
    part_of = (located.replace(b"locatedIn", b"partOf")
               .replace(b"located_in: RO:0001025", b"part_of: BFO:0000050")
               .replace(b"'located_in'", b"'part_of'")
               .replace(b"Anything located in a part", b"Anything that is part of a whole")
               .replace(b"%s resident", b"part of %s")
               .replace(b"Anything that is located in a %s.", b"Anything that is part of a %s."))
    return {
        1: {"locatedIn.yaml": located, "more/partOf.yaml": part_of},
        2: {"locatedIn.yaml": located + b"# a line added upstream before the second run\n",
            "more/partOf.yaml": part_of},
    }


def files_under(root):
    """{path with slashes: bytes} of every file under root."""
    found = {}
    for folder, _, names in os.walk(root):
        for name in names:
            path = os.path.join(folder, name)
            found[os.path.relpath(path, root).replace("\\", "/")] = read(path)
    return found


def run(tool, image, resources, work):
    """Makes equivalence/update_patterns/; returns (said, versions)."""
    if os.path.isdir(work):
        shutil.rmtree(work)
    shutil.copytree(os.path.join(resources, "equivalence", "dosdp", "project"),
                    os.path.join(work, "in", "project"))
    odkimage.write_bytes(os.path.join(work, "in", "external.txt"), EXTERNAL)
    for number, files in served(resources).items():
        for path, data in files.items():
            odkimage.write_bytes(os.path.join(work, "in", "served-%d" % number, path), data)
    os.makedirs(os.path.join(work, "out"))
    odkimage.write_text(os.path.join(work, "driver.sh"), DRIVER)
    odkimage.in_image(tool, image, ["sh", "/work/driver.sh"], mounts=[(work, "/work", "rw")],
                      network="none")

    root = os.path.join(resources, "equivalence", "update_patterns")
    if os.path.isdir(root):
        shutil.rmtree(root)
    odkimage.write_bytes(os.path.join(root, "external.txt"), EXTERNAL)
    said = []
    for number, files in served(resources).items():
        for path, data in files.items():
            odkimage.write_bytes(os.path.join(root, "served-%d" % number, path), data)
        printed = read(os.path.join(work, "out", "run-%d.txt" % number)).replace(b"\r\n", b"\n")
        odkimage.write_bytes(os.path.join(root, "run-%d.txt" % number), printed)
        after = files_under(os.path.join(work, "out", "after-%d" % number))
        for path, data in after.items():
            odkimage.write_bytes(os.path.join(root, "after-%d" % number, path), data)
        status = printed.decode("utf-8", "replace").strip().splitlines()[-1]
        said.append("run %d: %s, %d files" % (number, status, len(after)))
    versions = read(os.path.join(work, "out", "versions.txt")).decode("utf-8").splitlines()
    return said, versions
