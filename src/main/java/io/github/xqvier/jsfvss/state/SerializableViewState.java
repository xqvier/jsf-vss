/*
 * JSF Conversation State Saving - Serializable View State Model
 */
package io.github.xqvier.jsfvss.state;

import java.io.Serializable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Compact serializable carrier for saved component tree state.
 *
 * This object holds:
 * <ul>
 *   <li>A map of component states keyed by clientId (non-null saveState() results
 *       and StateHolderSaver wrappers for dynamic components)</li>
 *   <li>A list of pruned dynamic add/remove actions for replay</li>
 *   <li>An optional map of submitted values keyed by clientId, captured when
 *       {@code ViewStateSerializationUtils.save} is called with {@code saveSubmittedValues=true}</li>
 * </ul>
 *
 * The payload is designed to be lightweight, storing only non-null state deltas
 * to minimize serialization size.
 *
 * @author JSF Conversation State Saving
 */
public class SerializableViewState implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * Schema version for future compatibility. Currently 1.
     */
    private int schemaVersion = 1;

    /**
     * Map of component states keyed by clientId.
     * Values are:
     * - Non-null saveState() results for static components
     * - StateHolderSaver-like wrappers for dynamic components
     */
    private Map<String, Object> componentStates;

    /**
     * List of pruned dynamic action records (ADD and REMOVE actions).
     * May be null or empty if no dynamic actions were recorded.
     */
    private List<DynamicActionRecord> dynamicActions;

    /**
     * Submitted values for EditableValueHolder components, keyed by clientId.
     * Null unless save was called with {@code saveSubmittedValues=true}.
     */
    private Map<String, Object> submittedValues;

    /**
     * Creates a new empty serializable view state.
     */
    public SerializableViewState() {
        this.componentStates = new HashMap<>();
        this.dynamicActions = null;
    }

    /**
     * Creates a new serializable view state with the given component states.
     *
     * @param componentStates map of states keyed by clientId
     */
    public SerializableViewState(Map<String, Object> componentStates) {
        this.componentStates = componentStates != null ? componentStates : new HashMap<>();
        this.dynamicActions = null;
    }

    /**
     * Gets the schema version of this state object.
     *
     * @return the schema version
     */
    public int getSchemaVersion() {
        return schemaVersion;
    }

    /**
     * Sets the schema version of this state object.
     *
     * @param schemaVersion the version
     */
    public void setSchemaVersion(int schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    /**
     * Gets the component states map.
     *
     * @return map of states keyed by clientId
     */
    public Map<String, Object> getComponentStates() {
        return componentStates;
    }

    /**
     * Sets the component states map.
     *
     * @param componentStates map of states keyed by clientId
     */
    public void setComponentStates(Map<String, Object> componentStates) {
        this.componentStates = componentStates != null ? componentStates : new HashMap<>();
    }

    /**
     * Gets the list of dynamic action records.
     *
     * @return list of actions, or null if no actions were recorded
     */
    public List<DynamicActionRecord> getDynamicActions() {
        return dynamicActions;
    }

    /**
     * Sets the list of dynamic action records.
     *
     * @param dynamicActions list of actions
     */
    public void setDynamicActions(List<DynamicActionRecord> dynamicActions) {
        this.dynamicActions = dynamicActions;
    }

    /**
     * Gets the submitted values map.
     *
     * @return submitted values keyed by clientId, or null if not captured
     */
    public Map<String, Object> getSubmittedValues() {
        return submittedValues;
    }

    /**
     * Sets the submitted values map.
     *
     * @param submittedValues submitted values keyed by clientId
     */
    public void setSubmittedValues(Map<String, Object> submittedValues) {
        this.submittedValues = submittedValues;
    }

    /**
     * Returns true if this state has no component states and no dynamic actions.
     *
     * @return true if empty
     */
    public boolean isEmpty() {
        boolean hasComponentStates = componentStates != null && !componentStates.isEmpty();
        boolean hasDynamicActions  = dynamicActions  != null && !dynamicActions.isEmpty();
        boolean hasSubmittedValues = submittedValues  != null && !submittedValues.isEmpty();
        return !hasComponentStates && !hasDynamicActions && !hasSubmittedValues;
    }

    @Override
    public String toString() {
        return "SerializableViewState{" +
                "schemaVersion=" + schemaVersion +
                ", componentStates=" + (componentStates != null ? componentStates.size() : 0) + " entries" +
                ", dynamicActions=" + (dynamicActions != null ? dynamicActions.size() : 0) + " actions" +
                ", submittedValues=" + (submittedValues != null ? submittedValues.size() : 0) + " entries" +
                '}';
    }
}
