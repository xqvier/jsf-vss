# Plan 1: Refactor DynamicActionTracker To Event-Driven Listener

**Goal**: Refactor tracking so applications enable it purely through faces-config registration (no explicit register call), process add/remove events directly in the listener, and ignore events fired during initial buildView. Also add a practical README for library usage and faces-config integration.

## Implementation Steps

### 1. Refactor listener contract in `DynamicActionTracker`
- Remove `registerListener(FacesContext)` — no more explicit registration
- Remove `TRACKING_ENABLED_KEY` and all associated enable checks
- Keep context-backed storage helpers (`getDynamicActions`, `getDynamicComponents`) with lazy initialization returning the same mutable collection from context

### 2. Convert recording to instance event handling
- Change `recordAdd` and `recordRemove` from static to instance-private methods
- Implement `processEvent(SystemEvent)` dispatch:
  - `PostAddToViewEvent` → record add
  - `PreRemoveFromViewEvent` → record remove
- Add source/event guards:
  - `instanceof UIComponent` (not `UIViewRoot`)
  - Null parent checks
  - Parent in-view validation

### 3. Add buildView-phase filtering (Mojarra-like behavior)
- Introduce `shouldTrack(...)` gate to ignore events raised during initial view construction
- Gate strategy (spec-only, no Mojarra dependency):
  - Track only when parent is in view and parent/root initial state is already marked (`initialStateMarked()`)
  - This indicates post-build mutations, not baseline build events
- Preserve child index/facet detection logic for replay accuracy

### 4. Ensure utility compatibility after tracker refactor
- Keep reads from `DynamicActionTracker.getDynamicActions(context)` and `getDynamicComponents(context)`
- Remove assumptions about explicit tracker enabling flags
- Verify dynamic marker behavior remains consistent for save/restore paths
- Update marker references from string literal to tracker constant `DYNAMIC_COMPONENT_MARKER`

### 5. Add/refresh tests
- `processEvent` handles add/remove types correctly
- Events during build-phase are ignored
- Events after build-phase are recorded
- No explicit registration path remains

### 6. Add README usage documentation
- Purpose and scope of the library
- Dependency constraints (Jakarta Faces API only)
- Minimal save/restore example
- faces-config setup for system-event listeners (`PostAddToViewEvent`, `PreRemoveFromViewEvent`)
- Notes on buildView filtering and dynamic action replay semantics

## Key Files Modified
- `src/main/java/io/github/xqvier/jsfvss/util/DynamicActionTracker.java` — core listener refactor and gating logic
- `src/main/java/io/github/xqvier/jsfvss/ViewStateSerializationUtils.java` — compatibility cleanup and marker constant usage
- `src/test/java/io/github/xqvier/jsfvss/ViewStateSerializationUtilsTest.java` — update tests
- `README.md` — new end-user documentation
- `pom.xml` — verify dependencies

## Design Decisions
- **Activation**: Implicit by listener registration in faces-config (no Java API call)
- **Recording API**: Listener-internal (non-static); `processEvent` is the single entry point
- **BuildView suppression**: Required; implemented via spec-visible component state signals only
- **Documentation**: README becomes the primary onboarding entry

## Verification Steps
1. Run `mvn -q test` and confirm all tests pass
2. Validate no references remain to removed API (`registerListener`, `TRACKING_ENABLED_KEY`)
3. Validate listener works when configured only via faces-config
4. Confirm events produce actions only after build-phase
5. Verify save/restore still replays dynamic add/remove actions correctly

## Further Considerations
- If buildView gating via `initialStateMarked()` proves container-specific in edge cases, add a small companion phase listener to set a request flag after RestoreView/BuildView
- Keep `isListenerForSource` strict (`UIComponent` and not `UIViewRoot`) to reduce noise
