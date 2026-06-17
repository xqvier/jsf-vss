# Plan: Filter Transient State from Conversation-State Saves

## TL;DR

The issue: When saving component state in APPLICATION phase for later restoration in a *different request*, MyFaces includes UIViewRoot's transient state (which contains request-scoped data like "already rendered resources") in the saved state. On restore in a new request, this stale transient data is applied, preventing CSS/script resources from re-rendering.

**Root cause**: Transient state is lifecycle/request-specific and should never be persisted across requests. The current implementation calls `component.saveState()` which, even in APPLICATION phase, may include transient state already built during RENDER.

**Recommended approach**: Filter transient state at the save point by leveraging JSF's StateHelper transient map detection, rather than relying on MyFaces' phase-dependent behavior.

---

## Steps

### Phase 1: Research & Design (Planning)

1. **Understand transient state structure**
   - Determine if transient state is accessible from UIComponent after rendering (via StateHelper or direct inspection)
   - Identify the specific transient keys that are problematic (e.g., already-rendered resource tracker in UIViewRoot)
   - Check if filtering can be done generically (all transient data) vs. specifically (named keys)

2. **Design filtering strategy**
   - **Option A** (Recommended): After calling `component.saveState()`, clear known transient keys from the returned state map
   - **Option B**: Detect and filter at the StateHelper level before saveState is called
   - **Option C**: Override transient state on restore to ensure fresh transient instances

### Phase 2: Implementation

3. **Add transient-state filtering logic to save method**
   - Create a helper method to detect if a saved-state object contains transient data (is it a Map-like structure with transient keys?)
   - Add logic to remove transient keys from the saved state object *before* storing it in `componentStates`
   - Apply this filtering at or near [ViewStateSerializationUtils.java line 104-111](src/main/java/io/github/xqvier/jsfvss/ViewStateSerializationUtils.java#L104-L111) where `saveState()` is called

4. **Update DynamicComponentStateSaver if needed**
   - Check if `DynamicComponentStateSaver` also wraps transient state in its constructor
   - If so, apply the same filtering there

5. **Add helper method for transient filtering**
   - Create `private static Object filterTransientState(Object stateObj)` to sanitize state objects
   - Document which transient attributes are known to cause problems when persisted cross-request

### Phase 3: Verification

6. **Unit tests**
   - Create a test that verifies transient state is not included in saved state
   - Mock or use JSF test utilities to simulate UIViewRoot with transient state
   - Verify the filtered state is still valid for restore

7. **Integration testing**
   - Run existing tests to ensure no regression
   - Verify restore applies fresh transient state (or none) in new request

---

## Relevant Files

- [ViewStateSerializationUtils.java](src/main/java/io/github/xqvier/jsfvss/ViewStateSerializationUtils.java) — where `saveState()` is called; filtering logic goes here around line 104-111
- [DynamicComponentStateSaver.java](src/main/java/io/github/xqvier/jsfvss/util/DynamicComponentStateSaver.java) — may also need filtering if it captures transient state
- [ViewStateSerializationUtilsTest.java](src/test/java/io/github/xqvier/jsfvss/ViewStateSerializationUtilsTest.java) — add transient-state filtering tests

---

## Verification

1. Save state in APPLICATION phase on a view with rendered resources
2. Inspect saved `SerializableViewState` to confirm no transient data is present
3. Restore to a new UIViewRoot in a different request
4. Verify resources can be re-rendered without JSF's "already-rendered" cache preventing it

---

## Decisions

- **Scope**: Transient state filtering applies only to APPLICATION-phase saves. RENDER-phase saves (if used) would follow MyFaces' natural behavior.
- **Backward compatibility**: The change is safe—removing transient data from persisted state only affects cross-request restoration and cannot break existing behavior.
- **Generic vs. specific filtering**: Start with generic filtering (remove all transient state), not a blocklist of specific keys, to avoid hardcoding MyFaces internals.

---

## Key Finding from MyFaces Source

UIComponentBase.saveState() in MyFaces (api/src/main/java/jakarta/faces/component/UIComponentBase.java) uses this logic:

```java
Object transientState = null;
if (context.getCurrentPhaseId() != null &&
    !PhaseId.RENDER_RESPONSE.equals(context.getCurrentPhaseId()))
{
    transientState = saveTransientState(context);
}
```

**Critical insight**: MyFaces saves transient state during NON-RENDER phases (including APPLICATION phase). This is where the "already rendered resources" list gets captured and persisted.

For cross-request state persistence (your use case), transient state should NEVER be saved, regardless of phase.

## Transient State Structure

- UIComponent has a `TransientStateHelper` (JSF Spec)
- `component.saveState()` returns the non-transient portion of state
- Transient state is separately accessible via `saveTransientState(context)` method
- Returned state structure: Object[] array with transient state as element [index varies by state mode]

## Solution Approach

**Option**: Detect and remove transient state from saved component state at the jsf-vss library level.

Since jsf-vss doesn't directly control UIComponent.saveState(), we need to:
1. Call component.saveState() normally (gets both state and transient as per MyFaces phase logic)
2. Detect if the returned object includes transient state markers
3. Filter/remove transient data before storing in SerializableViewState

**Practical challenge**: Transient state structure is implementation-specific (MyFaces vs. other JSF implementations). We need to use reflection or public APIs to detect and filter it safely.


## Implementation Approaches (Choose One)

**Approach A: Clear transient state on restore (Simplest)**
- Don't filter at save time
- After restoring component state, explicitly clear transient state on the restored component
- In `clearTransientState`, call `UIComponent.getTransientStateHelper(false)`; if non-null, call `transientStateHelper.restoreTransientState(context, null)`
- Apply this to all restored components (including UIViewRoot) so transient state is reset to empty
- **Pro**: Simple, spec-aligned; **Con**: Transient data exists momentarily during restore

**Approach B: Use reflection to exclude transient from saveState() result (Medium)**
- Detect if component has `TransientStateHelper` (JSF Spec)
- Get transient state separately via reflection
- Reconstruct saveState() result without transient portion
- **Pro**: Cleaner state object never contains transient data; **Con**: Reflection required

**Approach C: Phase-aware filtering + clear on restore (Conservative)**
- Check if save is called outside RENDER_RESPONSE phase
- If so, apply Approach A (clear on restore)
- If in RENDER_RESPONSE, use original behavior
- **Pro**: Most conservative, aligns with MyFaces' own approach; **Con**: Complexity

**RECOMMENDATION**: Start with **Approach A** (clear on restore) because:
- UIComponent.restoreState() exists and should handle transient properly
- Explicit clearing ensures no cross-request transient pollution
- Works with all JSF implementations without reflection
- Least intrusive to existing behavior
