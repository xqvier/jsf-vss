/*
 * JSF Conversation State Saving - Dynamic Action Tracker
 */
package io.github.xqvier.jsfvss.util;

import static jakarta.faces.application.StateManager.IS_BUILDING_INITIAL_STATE;

import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.FacesContext;
import jakarta.faces.event.PostAddToViewEvent;
import jakarta.faces.event.PreRemoveFromViewEvent;
import jakarta.faces.event.SystemEvent;
import jakarta.faces.event.SystemEventListener;
import io.github.xqvier.jsfvss.state.DynamicActionRecord;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * JSF-spec listener for tracking dynamic component add/remove operations.
 *
 * This class provides:
 * <ul>
 *   <li>A SystemEventListener that observes component system events</li>
 *   <li>FacesContext attribute keys for storing tracked actions and components</li>
 *   <li>Static helper methods to access tracked data</li>
 * </ul>
 *
 * Integration with the save/restore utility:
 * <ol>
 *   <li>Register this listener in faces-config.xml for PostAddToViewEvent and PreRemoveFromViewEvent</li>
 *   <li>During the request, the listener tracks all component add/remove operations</li>
 *   <li>Call {@code ViewStateSerializationUtils.save(context, root)} to capture state
 *       and pruned action list</li>
 *   <li>Later, {@code ViewStateSerializationUtils.restore(context, root, state)} will
 *       replay the saved actions</li>
 * </ol>
 *
 * The tracker stores data in FacesContext attributes to avoid coupling with
 * JSF implementation internals.
 *
 * @author JSF Conversation State Saving
 */
public class DynamicActionTracker implements SystemEventListener {

    /**
     * FacesContext attribute key for the list of tracked dynamic actions.
     */
    public static final String DYNAMIC_ACTIONS_KEY = "io.github.xqvier.jsfvss.DYNAMIC_ACTIONS";

    /**
     * FacesContext attribute key for the map of tracked dynamic components.
     */
    public static final String DYNAMIC_COMPONENTS_KEY = "io.github.xqvier.jsfvss.DYNAMIC_COMPONENTS";

    /**
     * Per-component marker used by save/restore logic to identify dynamic nodes.
     */
    public static final String DYNAMIC_COMPONENT_MARKER = "io.github.xqvier.jsfvss.DYNAMIC_COMPONENT";

    /**
     * Gets the list of tracked dynamic action records from the FacesContext.
     *
     * @param context the FacesContext
     * @return the list of dynamic action records, or an empty list if none were tracked
     */
    @SuppressWarnings("unchecked")
    public static List<DynamicActionRecord> getDynamicActions(FacesContext context) {
        if (context == null) {
            return new ArrayList<>();
        }

        List<DynamicActionRecord> actions =
            (List<DynamicActionRecord>) context.getAttributes().get(DYNAMIC_ACTIONS_KEY);

        if (actions == null) {
            actions = new ArrayList<>();
            context.getAttributes().put(DYNAMIC_ACTIONS_KEY, actions);
        }

        return actions;
    }

    /**
     * Gets the map of tracked dynamic components from the FacesContext.
     *
     * @param context the FacesContext
     * @return the map of dynamic components keyed by clientId
     */
    @SuppressWarnings("unchecked")
    public static Map<String, UIComponent> getDynamicComponents(FacesContext context) {
        if (context == null) {
            return new HashMap<>();
        }

        Map<String, UIComponent> components =
            (Map<String, UIComponent>) context.getAttributes().get(DYNAMIC_COMPONENTS_KEY);

        if (components == null) {
            components = new HashMap<>();
            context.getAttributes().put(DYNAMIC_COMPONENTS_KEY, components);
        }

        return components;
    }

    /**
     * Records a dynamic add action.
     *
     * @param context the FacesContext
     * @param parent the parent component
     * @param child the child component being added
     * @param facetName the facet name (null if added to children list)
     */
    private void recordAdd(FacesContext context, UIComponent child) {
        UIComponent parent = child.getParent();
        if (context == null || parent == null || child == null) {
            return;
        }

        List<DynamicActionRecord> actions = getDynamicActions(context);
        String facetName = findFacetNameForComponent(parent, child);
        int childIndex = facetName == null ? parent.getChildren().indexOf(child) : -1;

        DynamicActionRecord action = new DynamicActionRecord(
            DynamicActionRecord.ADD,
            parent.getClientId(context),
            child.getClientId(context),
            child.getId(),
            facetName,
            childIndex
        );

        actions.add(action);

        // Also track the component for later reference
        Map<String, UIComponent> components = getDynamicComponents(context);
        components.put(child.getClientId(context), child);
        child.getAttributes().put(DYNAMIC_COMPONENT_MARKER, childIndex >= 0 ? childIndex : Boolean.TRUE);
    }

    /**
     * Records a dynamic remove action.
     *
     * @param context the FacesContext
     * @param parent the parent component
     * @param child the child component being removed
     * @param facetName the facet name (null if removed from children list)
     */
    private void recordRemove(FacesContext context, UIComponent child) {
        UIComponent parent = child.getParent();
        if (context == null || parent == null || child == null) {
            return;
        }

        List<DynamicActionRecord> actions = getDynamicActions(context);
        String facetName = findFacetNameForComponent(parent, child);
        int childIndex = facetName == null ? parent.getChildren().indexOf(child) : -1;

        DynamicActionRecord action = new DynamicActionRecord(
            DynamicActionRecord.REMOVE,
            parent.getClientId(context),
            child.getClientId(context),
            child.getId(),
            facetName,
            childIndex
        );

        actions.add(action);

        // Track the removed component for potential re-add
        Map<String, UIComponent> components = getDynamicComponents(context);
        components.put(child.getClientId(context), child);
    }

    @Override
    public void processEvent(SystemEvent event) {
        FacesContext context = FacesContext.getCurrentInstance();
        if (context == null) {
            return;
        }

        if (event instanceof PostAddToViewEvent) {
            UIComponent component = ((PostAddToViewEvent) event).getComponent();
            if (shouldTrack(context, component)) {
                recordAdd(context, component);
            }
        } else if (event instanceof PreRemoveFromViewEvent) {
            UIComponent component = ((PreRemoveFromViewEvent) event).getComponent();
            if (shouldTrack(context, component)) {
                recordRemove(context, component);
            }
        }
    }

    @Override
    public boolean isListenerForSource(Object source) {
        return source instanceof UIComponent && !(source instanceof UIViewRoot);
    }

    private boolean shouldTrack(FacesContext context, UIComponent component) {
        if (component == null || component instanceof UIViewRoot) {
            return false;
        }
        if (context.getAttributes().containsKey(IS_BUILDING_INITIAL_STATE)) {
            return false;
        }

        UIComponent parent = component.getParent();
        if (parent == null || !parent.isInView()) {
            return false;
        }

        // After initial buildView, baseline components are marked and subsequent
        // programmatic add/remove actions should be tracked.
        return parent.initialStateMarked();
    }

    private String findFacetNameForComponent(UIComponent parent, UIComponent child) {
        for (Map.Entry<String, UIComponent> entry : parent.getFacets().entrySet()) {
            if (entry.getValue() == child) {
                return entry.getKey();
            }
        }
        return null;
    }
}
