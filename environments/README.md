# Environment templates

Each directory is a base environment a teacher starts from: a Dockerfile on top of
[code-server](https://github.com/coder/code-server) (VS Code in the browser), a starter project in
`workspace/`, and three scripts in `/opt/proctorlab/`:

| Script | Used by |
|---|---|
| `check.sh` | the build: runs the starter's tests in a container **without network**, to prove the image works offline |
| `run.sh` | the **Run** button: builds the project and runs it (`main.py`, `main.js`, the Java class with a `main` method, the `main` target of the CMake project) |
| `test.sh` | the **Run tests** button |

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
