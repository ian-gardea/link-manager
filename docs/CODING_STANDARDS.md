# Coding standards

Add or update meaningful Javadoc when creating or changing Java code. Document class responsibilities and member contracts, including inputs, results, failure behavior, side effects and thread requirements where relevant. Document private helpers when their behavior is not obvious from the signature and implementation.

## Writing for maintainers

Assume the reader knows Java and is tracing an unfamiliar Link Manager operation. Explain the decision that makes the next line safe, especially where changing the order could lose data.

- Describe each package's responsibility and dependencies in `package-info.java`. Describe each class's role and the lifetime of resources it owns.
- Document constructors, methods and non-obvious fields. Identify units, sentinel values, cancellation results and who closes returned handles. Use Javadoc tags where they clarify the contract. Inherit interface documentation when the implementation adds no new obligations.
- Explain why a branch exists close to the branch. For longer operations, identify the steps, the point where the decision becomes durable and what remains safe to retry.
- For Swing callbacks, identify where work crosses the event thread boundary. Describe what was captured and how stale results are rejected.
- For tests, identify the scenario, observable outcome and required setup. Explain child-process roles, deliberate failures and why a wait or timing boundary matters.
- Keep build, lab and resource comments beside the setting they explain. Leave generated outputs and third-party wrapper code untouched.

## Maintenance checks

Review comments alongside implementation changes. Remove obsolete explanations, unused imports, abandoned experiments and temporary tracing. Keep deliberate failure probes and resources whose purpose is to hold a lock for a scope. Record suspected behavior defects separately from documentation changes.

Use the Java 8 toolchain and the dependency classpath from [Test strategy](TEST_STRATEGY.md). Generate private Javadoc as well as the public API so links in implementation notes are checked. This command checks markup, references and syntax. Review coverage separately because missing tags are excluded.

```powershell
& "$env:JAVA_HOME\bin\javadoc.exe" -private -encoding UTF-8 -Xdoclint:all,-missing -classpath $cp -d target/phase11-api (Get-ChildItem src,scripts -Recurse -Filter *.java).FullName
```
