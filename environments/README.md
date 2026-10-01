# Environment templates

Each directory is a base environment a teacher starts from: a Dockerfile on top of
[code-server](https://github.com/coder/code-server) (VS Code in the browser), a starter project in
`workspace/`, and `check.sh`, which the Runner Node runs in a container **without network** to prove
the image works offline. Everything the candidate needs (JDK, packages, dependencies, editor
extensions) is installed when the image is built; exam workspaces run with no network.

| Template | Toolchain | Files a teacher may replace |
|---|---|---|
| `java-maven` | Java 25, Maven 3.9, JUnit 6 | `pom.xml` (its dependencies are downloaded at build time) |
| `python` | Python 3, pytest, in a virtual environment | `requirements.txt` |
| `node` | Node.js 24, npm | `package.json` |
| `cpp` | GCC, CMake, clangd | — |

The Runner Node packs this directory into its jar and builds `environments/<template>` with the
teacher's files copied over `workspace/`.
