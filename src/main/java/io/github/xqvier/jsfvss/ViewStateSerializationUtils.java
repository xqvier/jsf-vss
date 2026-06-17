/*
 * JSF Conversation State Saving - View State Serialization Utility
 * 
 * This utility provides methods to save and restore UIComponent tree state
 * with support for dynamic component add/remove replay, without depending
 * on any Mojarra internals or ResponseStateManager.
 */
package io.github.xqvier.jsfvss;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.xqvier.jsfvss.state.DynamicActionRecord;
import io.github.xqvier.jsfvss.state.SerializableViewState;
import io.github.xqvier.jsfvss.util.DynamicActionTracker;
import io.github.xqvier.jsfvss.util.DynamicComponentStateSaver;

import jakarta.faces.FacesException;
import jakarta.faces.component.EditableValueHolder;
import jakarta.faces.component.TransientStateHelper;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UIData;
import jakarta.faces.component.visit.VisitContext;
import jakarta.faces.component.visit.VisitHint;
import jakarta.faces.component.visit.VisitResult;
import jakarta.faces.context.FacesContext;
import jakarta.faces.event.PostRestoreStateEvent;

/**
 * Utility for saving and restoring UIComponent tree state outside the
 * JSF ResponseStateManager framework.
 *
 * This class provides two core operations:
 * <ul>
 *   <li>{@link #save(FacesContext, UIComponent)}: captures component state,
 *       including dynamically added/removed components</li>
 *   <li>{@link #restore(FacesContext, UIComponent, Object)}: applies saved state
 *       to a component tree, replaying dynamic modifications in order</li>
 * </ul>
 *
 * The saved state is a Serializable object that captures:
 * <ul>
 *   <li>Per-component state deltas (non-null values from {@code saveState()})</li>
 *   <li>Full state for dynamically-added components (class + state + marker)</li>
 *   <li>Pruned list of dynamic add/remove actions for replay</li>
 * </ul>
 *
 * Dynamic action tracking requires integration with a JSF-spec listener
 * that observes component modifications during the request lifecycle.
 * See {@link io.github.xqvier.jsfvss.util.DynamicActionTracker} for details.
 *
 * @author JSF Conversation State Saving
 */
public class ViewStateSerializationUtils {


    /**
     * Saves the state of the given component subtree.
     *
     * <p>When {@code saveSubmittedValues} is {@code true}, the
     * {@link EditableValueHolder#getSubmittedValue() submittedValue} of every
     * non-null {@link EditableValueHolder} is captured in the same tree walk
     * and stored in the returned state. The restore methods will re-apply them
     * and fire {@link PostRestoreStateEvent} on each component.
     *
     * @param context             the FacesContext
     * @param root                the root component of the subtree to save (typically UIViewRoot,
     *                            but can be any UIComponent)
     * @param saveSubmittedValues {@code true} to also capture submitted values in the same pass
     * @return a Serializable object representing the saved state, or null if the
     *         root is transient or state capture fails
     * @throws IllegalArgumentException if context or root is null
     * @throws FacesException           if an error occurs during state capture
     */
    public static SerializableViewState save(FacesContext context, UIComponent root, boolean saveSubmittedValues) {
        if (context == null) {
            throw new IllegalArgumentException("FacesContext cannot be null");
        }
        if (root == null) {
            throw new IllegalArgumentException("Component root cannot be null");
        }

        if (root.isTransient()) {
            return null;
        }

        try {

            final Map<String, Object> componentStates = new HashMap<>();
            // Only allocate when the caller actually needs submitted values
            final Map<String, Object> submittedValuesMap = saveSubmittedValues ? new HashMap<>() : null;

            // Single visitTree pass: capture component-state deltas AND submitted values
            VisitContext visitContext = VisitContext.createVisitContext(context, null,
                    EnumSet.of(VisitHint.SKIP_ITERATION));

            root.visitTree(visitContext, (visitCtx, target) -> {
                if (target.isTransient()) {
                    return VisitResult.REJECT;
                }

                FacesContext fc = visitCtx.getFacesContext();
                String clientId = target.getClientId(fc);

                // --- component-state capture ---
                if (isComponentAddedDynamically(fc, target)) {
                    // Full state wrap for dynamically-added components
                    componentStates.put(clientId, new DynamicComponentStateSaver(fc, target));
                } else {
                    Object stateObj = target.saveState(fc);
                    if (stateObj != null) {
                        componentStates.put(clientId, stateObj);
                    }
                }

                // --- submitted-value capture (same pass, zero extra traversal) ---
                if (submittedValuesMap != null && target instanceof EditableValueHolder) {
                    Object sv = ((EditableValueHolder) target).getSubmittedValue();
                    if (sv != null) {
                        submittedValuesMap.put(clientId, sv);
                    }
                }

                return VisitResult.ACCEPT;
            });

            List<DynamicActionRecord> prunedActions = capturePrunedDynamicActions(context);

            SerializableViewState state = new SerializableViewState(componentStates);
            if (prunedActions != null && !prunedActions.isEmpty()) {
                state.setDynamicActions(prunedActions);
            }
            if (submittedValuesMap != null && !submittedValuesMap.isEmpty()) {
                state.setSubmittedValues(submittedValuesMap);
            }

            return state;
        } catch (RuntimeException e) {
            if (e instanceof FacesException) {
                throw (FacesException) e;
            }
            throw new FacesException("Error saving component tree state", e);
        }
    }

    /**
     * Restores the state of the given component subtree from a previously
     * saved state.
     *
     * This method applies component state deltas and replays dynamic add/remove
     * actions in order. The component tree should be freshly built from the
     * standard buildView process, and this method will apply the saved state
     * to match the previously-captured structure.
     *
     * @param context the FacesContext
     * @param root the root component of the subtree to restore
     * @param state the saved state object returned by a previous {@link #save(FacesContext, UIComponent)} call
     * @throws IllegalArgumentException if context, root, or state is null
     * @throws FacesException if state is of incorrect type or restore fails
     */
    public static void restore(FacesContext context, UIComponent root, SerializableViewState state) {
        if (context == null) {
            throw new IllegalArgumentException("FacesContext cannot be null");
        }
        if (root == null) {
            throw new IllegalArgumentException("Component root cannot be null");
        }
        if (state == null) {
            throw new IllegalArgumentException("State cannot be null");
        }

        try {
            // Validate state type
            if (!(state instanceof SerializableViewState)) {
                throw new IllegalArgumentException("State must be a SerializableViewState instance");
            }

            SerializableViewState viewState = (SerializableViewState) state;
            Map<String, Object> componentStates = viewState.getComponentStates();

            if (componentStates == null || componentStates.isEmpty()) {
                // No state to restore
                return;
            }

            List<DynamicActionRecord> dynamicActions = viewState.getDynamicActions();
            boolean hasDynamicActions = dynamicActions != null && !dynamicActions.isEmpty();
            // May be null when save was called without saveSubmittedValues=true
            final Map<String, Object> submittedValues = viewState.getSubmittedValues();

            if (!hasDynamicActions && isViewRootOnlyState(context, root, componentStates)) {
                restoreViewRootOnly(context, root, componentStates, submittedValues);
                return;
            }

            // Full tree restoration with lifecycle events
            VisitContext visitContext = VisitContext.createVisitContext(context, null,
                    EnumSet.of(VisitHint.SKIP_ITERATION, VisitHint.EXECUTE_LIFECYCLE));

            root.visitTree(visitContext, (visitCtx, target) -> {
                FacesContext fc = visitCtx.getFacesContext();
                String clientId = target.getClientId(fc);
                Object stateObj = componentStates.get(clientId);

                if (stateObj != null && !isComponentAddedDynamically(fc, target)) {
                    if (stateObj instanceof DynamicComponentStateSaver) {
                        DynamicComponentStateSaver saver = (DynamicComponentStateSaver) stateObj;
                        if (!saver.isComponentAddedDynamically()) {
                            target.restoreState(fc, saver.getSavedState());
                            clearTransientState(fc, target);
                        }
                    } else {
                        target.restoreState(fc, stateObj);
                        clearTransientState(fc, target);
                    }
                }

                // Restore submitted values.
                // Reset any UIData child row-index to -1 first: the state may have been captured
                // mid-request with a live row index, which would corrupt the clientId lookup.
                if (submittedValues != null && target instanceof EditableValueHolder) {
                    for (UIComponent child : target.getChildren()) {
                        if (child instanceof UIData) {
                            ((UIData) child).setRowIndex(-1);
                        }
                    }
                    Object sv = submittedValues.get(clientId);
                    if (sv != null) {
                        ((EditableValueHolder) target).setSubmittedValue(sv);
                    }
                }

                // Notify the component that its state has been externally restored
                target.processEvent(new PostRestoreStateEvent(target));

                return VisitResult.ACCEPT;
            });

            if (hasDynamicActions) {
                restoreDynamicActions(context, root, componentStates, dynamicActions, submittedValues);
            }
        } catch (RuntimeException e) {
            if (e instanceof FacesException) {
                throw (FacesException) e;
            }
            throw new FacesException("Error restoring component tree state", e);
        }
    }

    // ========== Private Helper Methods ==========

    /**
     * Checks if a component was added dynamically by looking at its marker attribute.
     */
    private static boolean isComponentAddedDynamically(FacesContext context, UIComponent component) {
        return component.getAttributes().containsKey(DynamicActionTracker.DYNAMIC_COMPONENT_MARKER);
    }

    /**
     * Captures dynamic actions from the FacesContext and returns a pruned list.
     * Pruning removes redundant add/remove pairs (ADD followed by REMOVE cancels out).
     */
    private static List<DynamicActionRecord> capturePrunedDynamicActions(FacesContext context) {
        List<DynamicActionRecord> rawActions = DynamicActionTracker.getDynamicActions(context);
        
        if (rawActions == null || rawActions.isEmpty()) {
            return null;
        }

        // Prune: remove ADD-REMOVE pairs where same component is added then removed
        List<DynamicActionRecord> prunedActions = new ArrayList<>();
        Set<String> seenRemovals = new HashSet<>();
        
        // Scan in reverse to identify removals
        for (int i = rawActions.size() - 1; i >= 0; i--) {
            DynamicActionRecord action = rawActions.get(i);
            if (action.isRemove()) {
                seenRemovals.add(action.getClientId());
            }
        }
        
        // Now scan forward and skip redundant pairs
        Set<String> pendingAdds = new HashSet<>();
        for (DynamicActionRecord action : rawActions) {
            if (action.isAdd()) {
                pendingAdds.add(action.getClientId());
                prunedActions.add(action);
            } else if (action.isRemove()) {
                // Check if this remove follows an add in the same sequence
                if (pendingAdds.contains(action.getClientId())) {
                    // Remove the last ADD for this component
                    prunedActions.removeIf(a -> a.isAdd() && a.getClientId().equals(action.getClientId()));
                    pendingAdds.remove(action.getClientId());
                } else {
                    // This is a true remove (component existed before)
                    prunedActions.add(action);
                    pendingAdds.remove(action.getClientId());
                }
            }
        }

        return prunedActions.isEmpty() ? null : prunedActions;
    }

    /**
     * Determines whether the saved state holds no per-component delta other than
     * (optionally) the root component's own state.
     */
    private static boolean isViewRootOnlyState(FacesContext context, UIComponent root,
                                                Map<String, Object> componentStates) {
        if (componentStates.isEmpty()) {
            return true;
        }
        
        if (componentStates.size() == 1) {
            String rootClientId = root.getClientId(context);
            return componentStates.containsKey(rootClientId);
        }
        
        return false;
    }

    /**
     * Restores only the root component's state, skipping full tree traversal.
     */
    private static void restoreViewRootOnly(FacesContext context, UIComponent root,
                                            Map<String, Object> componentStates,
                                            Map<String, Object> submittedValues) {
        String rootClientId = root.getClientId(context);
        Object rootState = componentStates.get(rootClientId);

        if (rootState != null) {
            root.pushComponentToEL(context, root);
            try {
                if (rootState instanceof DynamicComponentStateSaver) {
                    root.restoreState(context, ((DynamicComponentStateSaver) rootState).getSavedState());
                } else {
                    root.restoreState(context, rootState);
                }
                clearTransientState(context, root);
            } finally {
                root.popComponentFromEL(context);
            }
        }

        // Restore submitted value for the root itself (edge case: root is an EditableValueHolder)
        if (submittedValues != null && root instanceof EditableValueHolder) {
            Object sv = submittedValues.get(root.getClientId(context));
            if (sv != null) {
                ((EditableValueHolder) root).setSubmittedValue(sv);
            }
        }

        root.processEvent(new PostRestoreStateEvent(root));
    }

    /**
     * Builds a clientId -> component index and replays dynamic actions.
     */
    private static void restoreDynamicActions(FacesContext context, UIComponent root,
                                             Map<String, Object> componentStates,
                                             List<DynamicActionRecord> dynamicActions,
                                             Map<String, Object> submittedValues) {
        Map<String, UIComponent> componentIndex = buildClientIdIndex(context, root);
        for (DynamicActionRecord action : dynamicActions) {
            if (action.isAdd()) {
                restoreDynamicAdd(context, componentStates, action, componentIndex, submittedValues);
            } else if (action.isRemove()) {
                restoreDynamicRemove(context, action, componentIndex);
            }
        }
    }

    /**
     * Builds a clientId -> UIComponent index for the current subtree.
     */
    private static Map<String, UIComponent> buildClientIdIndex(FacesContext context, UIComponent root) {
        Map<String, UIComponent> index = new HashMap<>();
        
        VisitContext visitContext = VisitContext.createVisitContext(context, null,
                EnumSet.of(VisitHint.SKIP_ITERATION));
        
        root.visitTree(visitContext, (visitCtx, component) -> {
            index.put(component.getClientId(visitCtx.getFacesContext()), component);
            return VisitResult.ACCEPT;
        });

        return index;
    }

    /**
     * Indexes all descendants of a component in the given index.
     */
    private static void indexSubtree(FacesContext context, UIComponent root,
                                    Map<String, UIComponent> index) {
        VisitContext visitContext = VisitContext.createVisitContext(context, null,
                EnumSet.of(VisitHint.SKIP_ITERATION));
        
        root.visitTree(visitContext, (visitCtx, component) -> {
            index.put(component.getClientId(visitCtx.getFacesContext()), component);
            return VisitResult.ACCEPT;
        });
    }

    /**
     * Restores a single dynamic ADD action.
     */
    private static void restoreDynamicAdd(FacesContext context, Map<String, Object> componentStates,
                                         DynamicActionRecord action,
                                         Map<String, UIComponent> componentIndex,
                                         Map<String, Object> submittedValues) {
        UIComponent parent = componentIndex.get(action.getParentClientId());
        if (parent == null) {
            return;
        }

        UIComponent child = componentIndex.get(action.getClientId());

        // Check if child is already in place (optimization)
        boolean alreadyInPlace = child != null && action.getFacetName() == null &&
                child.getParent() == parent;

        // Remove child if it exists but is not already in the right place
        if (child != null && !alreadyInPlace) {
            if (action.getFacetName() == null) {
                parent.getChildren().remove(child);
            } else {
                parent.getFacets().remove(action.getFacetName());
            }
        }

        // If child doesn't exist, try to restore it from saved state
        if (child == null) {
            Object savedState = componentStates.get(action.getClientId());
            if (savedState instanceof DynamicComponentStateSaver) {
                DynamicComponentStateSaver saver = (DynamicComponentStateSaver) savedState;
                child = saver.restore(context);
            }
        }

        // If still no child, try to get it from dynamic components map
        if (child == null) {
            Map<String, UIComponent> dynamicComponents = DynamicActionTracker.getDynamicComponents(context);
            child = dynamicComponents.get(action.getClientId());
        }

        // Add the child if we have one
        if (child != null) {
            if (alreadyInPlace) {
                // Child is already in the right place, just mark it as dynamic
                child.getAttributes().put(DynamicActionTracker.DYNAMIC_COMPONENT_MARKER, true);
            } else if (action.getFacetName() != null) {
                // Add to facet
                parent.getFacets().put(action.getFacetName(), child);
                child.getAttributes().put(DynamicActionTracker.DYNAMIC_COMPONENT_MARKER, true);
            } else {
                // Add to children list at correct index
                int childIndex = action.getChildIndex();
                if (childIndex >= 0 && childIndex <= parent.getChildCount()) {
                    parent.getChildren().add(childIndex, child);
                } else {
                    parent.getChildren().add(child);
                }
                child.getAttributes().put(DynamicActionTracker.DYNAMIC_COMPONENT_MARKER, true);
            }

            // Index the child and its subtree for nested dynamic actions
            componentIndex.put(action.getClientId(), child);
            if (child.getChildCount() > 0 || child.getFacetCount() > 0) {
                indexSubtree(context, child, componentIndex);
            }

            clearTransientState(context, child);

            // Restore submitted value for this newly inserted dynamic component
            if (submittedValues != null && child instanceof EditableValueHolder) {
                Object sv = submittedValues.get(action.getClientId());
                if (sv != null) {
                    ((EditableValueHolder) child).setSubmittedValue(sv);
                }
            }

            // Notify the component that its state has been externally restored
            child.processEvent(new PostRestoreStateEvent(child));

            // Track the restored component
            Map<String, UIComponent> dynamicComponents = DynamicActionTracker.getDynamicComponents(context);
            dynamicComponents.put(action.getClientId(), child);
        }
    }

    /**
     * Restores a single dynamic REMOVE action.
     */
    private static void restoreDynamicRemove(FacesContext context, DynamicActionRecord action,
                                            Map<String, UIComponent> componentIndex) {
        UIComponent child = componentIndex.get(action.getClientId());
        if (child == null) {
            return;
        }

        UIComponent parent = child.getParent();
        if (parent == null) {
            return;
        }

        // Remove from facet or children list
        if (action.getFacetName() != null) {
            parent.getFacets().remove(action.getFacetName());
        } else {
            parent.getChildren().remove(child);
        }

        // Remove from index
        componentIndex.remove(action.getClientId());

        // Track the removed component for potential re-add
        Map<String, UIComponent> dynamicComponents = DynamicActionTracker.getDynamicComponents(context);
        dynamicComponents.put(action.getClientId(), child);
    }

    /**
     * Clears transient state so request-scoped transient data is not reused
     * across requests after restore.
     */
    private static void clearTransientState(FacesContext context, UIComponent component) {
        TransientStateHelper transientStateHelper = component.getTransientStateHelper(false);
        if (transientStateHelper != null) {
            transientStateHelper.restoreTransientState(context, null);
        }
    }
}

