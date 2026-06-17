# JSF Serializable Tree Save/Restore Utility Implementation Plan

## Overview

Build a standalone utility in jsf-vss that saves/restores partial state for any UIComponent subtree (including UIViewRoot), with full dynamic ADD/REMOVE replay and no Mojarra imports. The utility will accept FacesContext + UIComponent and return/consume Serializable payloads optimized for size by storing only non-null deltas and compact dynamic-action records.

## Implementation Steps

### Step 1: Create Main Utility Class

Create `ViewStateSerializationUtils` directly in `jsf-vss/src/main/java/io/github/xqvier/jsfvss/`:
- `save(FacesContext context, UIComponent root): Serializable`
- `restore(FacesContext context, UIComponent root, Serializable state): void`
- Validate arguments and fail fast on incompatible payloads
- Use subpackages (`.state`, `.util`, `.internal`) for helper classes and supporting objects

### Phase 1: Core State Model (parallel with Phase 2)

Define a small serializable carrier type dedicated to this utility:
1. One serializable root object containing `componentStates` + `dynamicActions`
2. Store component states as clientId-keyed entries
3. Store dynamic actions as compact serializable tuples/records: `action type + parentId + clientId + id + facet`
4. Ensure carrier fields remain Serializable-friendly and do not require every `saveState()` value to be Serializable at compile time

### Phase 2: Utility Helper Classes (parallel with Phase 1)

Create helper classes in `.util` and `.state` subpackages:
- State model and dynamic action record classes
- Component state saver wrapper (internal StateHolder-like wrapper)
- Dynamic tracking listener and utilities
- Validate arguments and payload type with clear `IllegalArgumentException`/`FacesException` semantics
- Keep methods transport-agnostic (no ResponseStateManager responsibilities)

### Phase 3: Save Algorithm in ViewStateSerializationUtils

Implement `save(FacesContext context, UIComponent root)`:

1. **Traverse subtree** with `visitTree(SKIP_ITERATION)` and ignore transient nodes
2. **Capture per-component state** by clientId:
   - **Static components**: call `component.saveState(context)`, store only non-null values
   - **Dynamic components**: wrap using internal lightweight StateHolder-like saver that records:
     - Component class name
     - Full saved state
     - Dynamic component marker
3. **Read and serialize dynamic actions**:
   - Retrieve action tracking from JSF-spec observable markers/listeners available from FacesContext/component attributes (not Mojarra internals)
   - Serialize compact action entries
4. **Prune redundant action pairs** before persistence:
   - ADD→REMOVE pairs cancel out
   - REMOVE→ADD pairs are preserved
5. **Return final Serializable payload** (lightweight representation)

### Phase 4: Restore Algorithm in ViewStateSerializationUtils

Implement `restore(FacesContext context, UIComponent root, Serializable state)`:

1. **Decode/validate payload**
2. **Build clientId→component index** over current subtree once (O(n) single visitTree pass) to keep replay O(n), then keep it synchronized during add/remove
3. **Restore non-dynamic component state** in a visitTree pass with `SKIP_ITERATION + EXECUTE_LIFECYCLE` hints:
   - Skip components that must be restored via dynamic replay
   - Check if state is a StateHolderSaver wrapper; if so, skip restore if component was added dynamically
4. **Replay dynamic actions** in recorded order:
   - **ADD**: 
     - Resolve parent by clientId (O(1) from index)
     - Resolve child: already present → skip re-add (optimization), or saved wrapper restore, or tracked removed map
     - Place child/facet at recorded location
     - Refresh index (and index entire added subtree for nested actions)
   - **REMOVE**: 
     - Find child by clientId
     - Remove from parent children/facets
     - Cache removed instance for potential re-add
     - Refresh index
5. **Handle nested dynamic replay** safely: index entire added subtree so later actions targeting descendants resolve to live components

### Phase 5: Dynamic Tracking Hooks via Spec-Only APIs

Add JSF-spec listener/helper (can be prototyped earlier):
1. Add a JSF-spec listener (e.g., `SystemEventListener`/`ComponentSystemEvent` listener) that records dynamic ADD/REMOVE operations during request lifecycle into FacesContext attributes
2. Define constants/keys in jsf-vss package for action list and dynamic metadata
3. Document integration points so callers can enable tracking before `save()` is invoked

### Phase 6: Tests

Add focused unit/integration tests in jsf-vss:
1. Static-only component state round-trip
2. Dynamic ADD
3. Dynamic REMOVE
4. REMOVE then ADD (re-add)
5. Nested dynamic subtree
6. Facet add/remove
7. Transient component behavior
8. Invalid payload type handling
9. Serialization round-trip of returned state (size/shape sanity check)

### Phase 7: Verification and Hardening

1. Run `mvn -q test` in jsf-vss and confirm all tests pass
2. Run static search for forbidden dependencies: verify no `org.glassfish.mojarra` imports in jsf-vss sources
3. Confirm returned state type is `Serializable`
4. Confirm restore behaves correctly when root is `UIViewRoot` and when root is a nested `UIComponent`
5. Validate payload remains compact: component map contains only non-null state entries and pruned dynamic actions

## Target File Structure

```
jsf-vss/src/main/java/io/github/xqvier/jsfvss/
├── ViewStateSerializationUtils.java          (main utility class, public API)
├── state/
│   ├── SerializableViewState.java            (compact serializable state carrier)
│   └── DynamicActionRecord.java              (compact serializable dynamic action entry)
├── util/
│   ├── DynamicComponentStateSaver.java       (internal StateHolder-like wrapper)
│   └── DynamicActionTracker.java             (spec-only tracking helper/listener + keys)
└── ... (other subpackages as needed)

jsf-vss/src/test/java/io/github/xqvier/jsfvss/
├── ViewStateSerializationUtilsTest.java      (primary algorithm tests)
└── ViewStateSerializationRoundTripTest.java  (serialization and replay regression tests)
```

## Key Algorithms & Pitfalls

| Issue | Solution |
|-------|----------|
| **Dynamic action explosion** | Prune add/remove pairs in O(n) single pass before saving; prevents exponential growth |
| **O(n²) action replay** | Build clientId index ONCE, resolve each action's parent/child in O(1). No per-action visitTree |
| **Position recovery** | Store child position in dynamic component marker to avoid O(n) indexOf per dynamic add |
| **Redundant re-adds** | Check if child already under parent → skip remove+re-add (each is O(n) in list) |
| **Faceted vs child** | Faceted components use facet name; children use integer index in dynamic marker |
| **Unwrapping dynamic adds** | In tree walk: check state wrapper's dynamic marker → skip restore (replay will handle it) |
| **hasDynamicComponents hint** | If no saved actions → optimization: skip per-component dynamic marker attribute lookup |

## Critical Serialization Format

- **Component State**: Map keyed by clientId, values are non-null `saveState()` results or StateHolderSaver wrappers
- **DynamicActionRecord**: Compact tuple `[action, parentClientId, clientId, id, facetName]`
- **StateHolderSaver wrapper**: `[className, savedState, isDynamic]` (captures full state for dynamic reconstruction)
- **Root Serializable**: Compact object with `componentStates` (Map) and `dynamicActions` (List)

## Dependencies

- **Required**: `jakarta.faces-api` (4.0.1)
- **Forbidden**: No `org.glassfish.mojarra` imports
- **Internal**: Only lightweight helpers written in jsf-vss for general-purpose needs

## Key Design Decisions

1. **Public API** uses `FacesContext + UIComponent` (not UIViewRoot-only) to support whole view and subtree use cases
2. **Utility supports** both dynamic ADD and dynamic REMOVE replay
3. **Public signatures** expose `Serializable` state; internal representation should favor compact arrays/maps if that reduces payload size
4. **No Mojarra dependency**: only Jakarta Faces API and local lightweight helpers
5. **ResponseStateManager** persistence/retrieval explicitly out of scope for this utility

## Further Considerations

1. **Dynamic tracking integration**: provide both explicit helper registration API and fallback "no actions recorded" behavior for callers that only need static component restoration

2. **Payload compatibility**: version the serializable root object (e.g., small `schemaVersion` field) to support non-breaking future extensions

3. **Failure policy**: fail-fast on incompatible payload/root mismatch rather than silent partial restore to avoid hidden state corruption

## Verification Checklist

- [ ] Step 1: Main utility class created with method signatures
- [ ] Phase 1: State model classes (carrier, dynamic action record)
- [ ] Phase 2: Helper classes (state saver, tracking listener)
- [ ] Phase 3: Save algorithm implemented and compiles
- [ ] Phase 4: Restore algorithm implemented and compiles
- [ ] Phase 5: Dynamic tracking hooks integrated
- [ ] Phase 6: All tests written and passing
- [ ] Phase 7: No Mojarra imports, Serializable constraint verified
- [ ] All tests pass with `mvn -q test`
- [ ] Serialization round-trip validates payload size
