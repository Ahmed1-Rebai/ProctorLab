# Environment templates

Each directory is a base environment a teacher starts from: a Dockerfile on top of
[code-server](https://github.com/coder/code-server) (VS Code in the browser), a starter project in
`workspace/`, and three scripts in `/opt/proctorlab/`:

| Script | Used by |
|---|---|
| `check.sh` | the build: runs the starter's tests in a container **without network**, to prove the image works offline |
| `run.sh` | the **Run** button: builds the project and runs it (`main.py`, `main.js`, the Java class with a `main` method, the `main` target of the CMake project) |
| `test.sh` | the **Run tests** button |

Every image's entrypoint is `/opt/proctorlab/start-ide.sh` (one file for all templates, in `_common/`, merged into each build): it
starts code-server for the candidate. In an exam the Runner Node runs the container with a **read-only root file system** and three small RAM
disks (the project, the editor's own data, `/tmp`), so nothing a candidate runs can fill the host's disk; the script points the editor's data
at its RAM disk, puts the starter project in the empty project disk, and, for a workspace that is being restored from an autosave, waits for the
runner to put the files in first (`PROCTORLAB_RESTORE`, the marker file `.proctorlab-restored`). A plain `docker run` of the image works as before.

`run.sh` and `test.sh` do not run in the candidate's editor but in a **sandbox of the shared pool** (see the README): a
throw-away container from the same image, with a read-only root, no network, and a RAM disk holding a copy of the
candidate's files. The build checks both of them there before the image is accepted.

Everything the candidate needs (JDK, packages, dependencies, editor extensions) is installed when the image is
built; exam workspaces run with no network. The editor's AI chat is turned off in every template.

| Template | Toolchain | Files a teacher may replace |
|---|---|---|
| `java-maven` | Java 25, Maven 3.9, JUnit 6 | `pom.xml` (its dependencies are downloaded at build time) |
| `python` | Python 3, pytest, in a virtual environment | `requirements.txt` |
| `node` | Node.js 24, npm | `package.json` |
| `cpp` | GCC, CMake, clangd | — |

The Runner Node packs this directory into its jar and builds `environments/<template>` with the
teacher's files copied over `workspace/`.

## Examples for the grading

Each template has an `example/` directory: `hidden/` holds hidden tests of the "extend the calculator" exam and
`solution/` its reference solution (a Java, Python or Node project with ten tests; five programs for C++). The web app's
**Use the example** button fills a coding task with them. They are packed into the API's jar, and are not part of the image.

Grading runs `/opt/proctorlab/grade.sh` in a sandbox of the pool, after the candidate's files, the solution and the
hidden tests were unpacked in the workspace folder (in that order, so the teacher's files win). It writes JUnit XML
reports, which the runner reads. The script puts back the build file from the image (`pom.xml`, `package.json`), so a
candidate cannot switch tests off, and for Java it only keeps the hidden tests. The C++ hidden tests are files named
`hidden_*.cpp`, each a program that exits with 0 when it passes and is linked with the `calculator` library.

## Building an image by hand

```bash
environments/build.sh java-maven            # -> plt-test/java-maven:dev (any template; a second argument sets the tag)
```

The Runner Node merges `_common/` and the template directory the same way, so a hand-built image is the one the platform would build. The
Docker tests of the runner (`EnvironmentImagesDockerTest`, the workspace escape and recovery tests) use these images:
`PROCTORLAB_TEST_IMAGES=java-maven=plt-test/java-maven:dev,python=plt-test/python:dev ./mvnw -pl runner-node -am test`.
