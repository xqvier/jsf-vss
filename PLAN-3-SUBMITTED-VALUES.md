# Plan 3: Add Submitted-Value Capture to Save/Restore

**Goal**: Add optional capture and restore of submitted values from `EditableValueHolder` components in the same view traversal, including proper handling of UIData row-index state and PostRestoreStateEvent notification, following patterns from SBF's `SaveCustomStateVisitCallback` and `RestoreCustomStateVisitCallback`.

## Implementation Steps

### 1. Extend SerializableViewState with Submitted Values Field
- Add `Map<String, Object> submittedValues` field (keyed by clientId)
- Add getter/setter methods: `getSubmittedValues()` / `setSubmittedValues()`
- Only populated when `save()` is called with `saveSubmittedValues=true`
- Update `isEmpty()` to account for submitted values
- Update `toString()` to include submitted-values count
- Update javadoc to document the new field and when it's populated

### 2. Update Save Method with Boolean Flag Overload
- Create overload pair:
  - `save(FacesContext, UIComponent)` → delegates to `save(context, root, false)` (backward compatible)
  - `save(FacesContext, UIComponent, boolean saveSubmittedValues)` → main implementation
- **Critical optimization**: Use single `visitTree` pass to capture BOTH:
  - Component state deltas (existing behavior)
  - Submitted values (new) — only when `saveSubmittedValues=true`
- Allocate `submittedValuesMap` only when requested (zero overhead for callers who don't need it)
- For each visited component:
  1. Save component state (existing)
  2. If `submittedValuesMap != null` AND component is `EditableValueHolder`:
     - Get submitted value via `getSubmittedValue()`
     - Store in map if non-null
- Only populate `state.setSubmittedValues()` if map is non-empty

### 3. Update Restore Method Full-Tree Path
In the full tree `visitTree` lambda:

**Before state restoration**:
- Get `submittedValues` from state (may be null)
- Only process if non-null

**State restoration** (existing):
- Restore component state deltas

**Submitted value restoration** (new):
- **Before applying submitted value, reset UIData row indices**:
  - For each child of target that is a `UIData`: `setRowIndex(-1)`
  - Rationale: Prevents stale row-indexed clientId lookups (mirrors SBF's `RestoreCustomStateVisitCallback`)
- Get submitted value from map for this component's clientId
- If non-null AND target is `EditableValueHolder`:
  - Call `setSubmittedValue(sv)`

**Post-restore notification** (new):
- Fire `new PostRestoreStateEvent(target)` on every visited component
- Signals to components that state has been externally restored
- Consistent with JSF lifecycle and SBF's pattern

### 4. Update Restore Method Root-Only Optimization
In `restoreViewRootOnly` (fast path when no dynamic actions + only root state):
- Add `Map<String, Object> submittedValues` parameter
- Apply submitted value to root if it's an `EditableValueHolder` and has an entry
- Fire `PostRestoreStateEvent` on root

### 5. Update Dynamic Action Replay Paths
Thread `submittedValues` through the dynamic action restoration:

**In `restoreDynamicActions`**:
- Accept `Map<String, Object> submittedValues` parameter
- Pass to `restoreDynamicAdd` calls

**In `restoreDynamicAdd`** (after reconstructed child is inserted into parent):
- Get submitted value for this child's clientId
- If non-null AND child is `EditableValueHolder`:
  - Call `setSubmittedValue(sv)`
- Fire `PostRestoreStateEvent(child)`
- Rationale: Dynamically added components are reconstructed from scratch; submitted values must be applied post-insertion

### 6. Add Required Imports
- `EditableValueHolder` — for instance check and `setSubmittedValue()` call
- `UIData` — for `setRowIndex(-1)` reset
- `PostRestoreStateEvent` — for post-restore lifecycle notification

## Key Files Modified
- `src/main/java/io/github/xqvier/jsfvss/state/SerializableViewState.java`
  - Add `submittedValues` field, getter/setter
  - Update `isEmpty()` and `toString()`

- `src/main/java/io/github/xqvier/jsfvss/ViewStateSerializationUtils.java`
  - Add imports: `EditableValueHolder`, `UIData`, `PostRestoreStateEvent`
  - Split `save()` into backward-compatible overloads with boolean flag
  - Fold submitted-value capture into single `visitTree` in `save()`
  - Update `restore()` main visitTree for UIData row-index reset + submitted-value apply + PostRestoreStateEvent
  - Update `restoreViewRootOnly()` signature and implementation
  - Update `restoreDynamicActions()` and `restoreDynamicAdd()` signatures to thread `submittedValues`

## Design Decisions

### Single-Pass Optimization
- Submitted-value capture happens in the same `visitTree` as component-state capture
- Avoids second tree traversal (which would be O(n) overhead on large trees)
- Zero cost for callers who don't need submitted values (`saveSubmittedValues=false`)

### UIData Row-Index Reset
- Mirror SBF's `RestoreCustomStateVisitCallback` approach
- Prevent stale row indices corrupting clientId lookups when state was captured mid-iteration
- Set to `-1` before applying submitted value to any `EditableValueHolder`

### PostRestoreStateEvent per Component
- Fired on every visited component after state restoration
- Allows components to react to external state changes
- Consistent with SBF pattern and JSF lifecycle expectations
- Should be fired for both static and dynamic components

### Backward Compatibility
- `save(context, root)` remains unchanged (delegates with `false` flag)
- Existing code not passing `saveSubmittedValues` continues to work
- No breaking changes to public API

## Validation Steps
1. Compile: `mvn -q clean compile` — verify all new imports and method signatures
2. Test: `mvn -q test` — confirm all tests pass
3. Manual verification:
   - `save()` without flag works (backward compatible)
   - `save()` with `true` flag captures submitted values
   - `restore()` applies submitted values correctly
   - UIData row-index is reset appropriately
   - PostRestoreStateEvent is fired for all components
   - Dynamic components receive submitted values post-insertion

## Edge Cases Handled
- **Null submitted values**: Only stored if non-null (no spurious map entries)
- **No submitted values requested**: `submittedValuesMap` not allocated (zero overhead)
- **Dynamic components**: Submitted values reapplied after tree insertion
- **UIData iteration state**: Row-index reset prevents stale lookups
- **Root-only optimization**: Submitted values applied to root as well

## Further Considerations
- Could extend to also capture `localValue` if needed by callers
- Could add filtering option to selectively capture only certain component types
- Validation state (valid/invalid) not captured; relies on submitted-value presence
