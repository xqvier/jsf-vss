/*
 * JSF Conversation State Saving - Dynamic Action Record
 */
package io.github.xqvier.jsfvss.state;

import java.io.Serializable;

/**
 * Compact serializable record of one dynamic component add or remove action.
 *
 * This class captures the minimal information needed to replay a dynamic
 * modification to the component tree:
 * <ul>
 *   <li>Action type (ADD or REMOVE)</li>
 *   <li>Parent component's clientId</li>
 *   <li>Child component's clientId</li>
 *   <li>Child component's id</li>
 *   <li>Facet name (null if child is in getChildren(), non-null if in getFacets())</li>
 *   <li>Child index (for sorting during ADD to children list)</li>
 * </ul>
 *
 * @author JSF Conversation State Saving
 */
public class DynamicActionRecord implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * Action type: ADD
     */
    public static final String ADD = "ADD";

    /**
     * Action type: REMOVE
     */
    public static final String REMOVE = "REMOVE";

    /**
     * The action: either "ADD" or "REMOVE".
     */
    private String action;

    /**
     * The clientId of the parent component.
     */
    private String parentClientId;

    /**
     * The clientId of the child component being added or removed.
     */
    private String clientId;

    /**
     * The id of the child component (used when recreating the component).
     */
    private String id;

    /**
     * The facet name if the child is in a facet, null if in getChildren().
     */
    private String facetName;

    /**
     * The index where the child should be inserted in the parent's children list.
     * Only applicable for non-faceted children.
     */
    private int childIndex;

    /**
     * Creates a new dynamic action record.
     */
    public DynamicActionRecord() {
        this.childIndex = -1;
    }

    /**
     * Creates a new dynamic action record with the given parameters.
     *
     * @param action the action type (ADD or REMOVE)
     * @param parentClientId the parent component's clientId
     * @param clientId the child component's clientId
     * @param id the child component's id
     * @param facetName the facet name (null if in children list)
     * @param childIndex the index in parent's children list
     */
    public DynamicActionRecord(String action, String parentClientId, String clientId, 
                               String id, String facetName, int childIndex) {
        this.action = action;
        this.parentClientId = parentClientId;
        this.clientId = clientId;
        this.id = id;
        this.facetName = facetName;
        this.childIndex = childIndex;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getParentClientId() {
        return parentClientId;
    }

    public void setParentClientId(String parentClientId) {
        this.parentClientId = parentClientId;
    }

    public String getClientId() {
        return clientId;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getFacetName() {
        return facetName;
    }

    public void setFacetName(String facetName) {
        this.facetName = facetName;
    }

    public int getChildIndex() {
        return childIndex;
    }

    public void setChildIndex(int childIndex) {
        this.childIndex = childIndex;
    }

    /**
     * Returns true if this is an ADD action.
     */
    public boolean isAdd() {
        return ADD.equals(action);
    }

    /**
     * Returns true if this is a REMOVE action.
     */
    public boolean isRemove() {
        return REMOVE.equals(action);
    }

    @Override
    public String toString() {
        return "DynamicActionRecord{" +
                "action='" + action + '\'' +
                ", parentClientId='" + parentClientId + '\'' +
                ", clientId='" + clientId + '\'' +
                ", id='" + id + '\'' +
                ", facetName='" + facetName + '\'' +
                ", childIndex=" + childIndex +
                '}';
    }
}
