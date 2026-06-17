# AGENTS

This file defines practical guidance for AI coding agents working in this repository.

## Scope

- Repository: jsf-vss
- Language: Java 17
- Build tool: Maven
- Runtime API dependency: Jakarta Faces API 4.0.1
- Principle: keep implementation JSF-spec based, with no Mojarra internals in library code

## Project Intent

This library serializes and restores JSF component tree state outside ResponseStateManager, including:

- Component state deltas keyed by clientId
- Dynamic add and remove replay
- Optional submitted-value capture and restore for EditableValueHolder components

Core class roles:

- ViewStateSerializationUtils: save and restore orchestration
- DynamicActionTracker: event-driven dynamic action tracking via JSF system events
- SerializableViewState: serializable transport model
- DynamicComponentStateSaver: wraps dynamic component reconstruction data

## Non-Negotiable Behavior

- Dynamic tracking activation is listener-driven through faces-config system-event-listener registration.
- Do not reintroduce explicit registration APIs or runtime enable flags.
- BuildView baseline events must be filtered out from tracked actions.
- Save without submitted-values flag must remain low-overhead and backward compatible.
- Restore must continue to apply submitted values and fire PostRestoreStateEvent where implemented.
- Keep marker and context keys consistent with current jsfvss naming.

## Coding Rules For Agents

- Preserve public API compatibility unless the task explicitly requests a breaking change.
- Prefer small, targeted edits. Do not reformat unrelated code.
- Keep implementation framework-agnostic to JSF spec APIs.
- Maintain existing package namespace: io.github.xqvier.jsfvss.
- Preserve existing behavior around transient components and clientId uniqueness checks.
- Keep dynamic replay logic deterministic and order-preserving.
- Add concise comments only where logic is non-obvious.
- Every new `.java` file under `src/main/java` and `src/test/java` MUST begin with the project's EPL 2.0 / GPL 2.0 + Classpath Exception license header before the `package` declaration. Use an existing source file (for example `src/main/java/io/github/xqvier/jsfvss/ViewStateSerializationUtils.java`) as the canonical template. Do not remove or alter the Oracle copyright line or the `SPDX-License-Identifier: EPL-2.0 OR GPL-2.0 WITH Classpath-exception-2.0` line.

## Testing And Validation

Use these commands from repository root:

- mvn -q clean test
- mvn -q test

Before finishing a change, verify:

- Compile and tests pass
- No Mojarra internal imports added
- Save and restore flows still cover dynamic actions and state replay

## File Areas Most Likely To Change

- src/main/java/io/github/xqvier/jsfvss/ViewStateSerializationUtils.java
- src/main/java/io/github/xqvier/jsfvss/util/DynamicActionTracker.java
- src/main/java/io/github/xqvier/jsfvss/state/SerializableViewState.java
- src/main/java/io/github/xqvier/jsfvss/util/DynamicComponentStateSaver.java
- src/test/java/io/github/xqvier/jsfvss/ViewStateSerializationUtilsTest.java
- README.md

## Change Review Checklist

- Are null checks and IllegalArgumentException behavior preserved for public methods?
- Are restore lifecycle expectations preserved, including PostRestoreStateEvent handling?
- Is UIData row-index handling still safe during restore?
- Are dynamic ADD/REMOVE pruning and replay semantics unchanged unless intentionally updated?
- Is faces-config listener documentation still accurate when behavior changes?

## Documentation Expectations

When behavior changes:

- Update README usage and integration notes
- Update or add plan markdown files when the user explicitly asks for plan documentation
- Keep examples aligned with actual package names and method signatures
