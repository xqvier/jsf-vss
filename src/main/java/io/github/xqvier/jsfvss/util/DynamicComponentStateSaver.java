/*
 * JSF Conversation State Saving - Dynamic Component State Saver
 */
package io.github.xqvier.jsfvss.util;

import jakarta.faces.component.UIComponent;
import jakarta.faces.context.FacesContext;
import java.io.Serializable;

/**
 * Internal wrapper for the full state of a dynamically-added UIComponent.
 *
 * Unlike static components that are reconstructed during buildView and then
 * have their state restored via {@code saveState()}/{@code restoreState()},
 * dynamically-added components must be fully reconstructed during the restore
 * phase because they do not exist in the fresh tree.
 *
 * This wrapper captures:
 * <ul>
 *   <li>The component class name (for reconstruction via reflection)</li>
 *   <li>The full saved state from the component</li>
 *   <li>A flag indicating the component was dynamically added</li>
 * </ul>
 *
 * @author JSF Conversation State Saving
 */
public class DynamicComponentStateSaver implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * The fully-qualified class name of the component.
     */
    private String componentClassName;

    /**
     * The full saved state of the component (from saveState()).
     */
    private Object savedState;

    /**
     * Flag indicating this component was dynamically added.
     */
    private boolean componentAddedDynamically;

    /**
     * Creates a new dynamic component state saver.
     */
    public DynamicComponentStateSaver() {
    }

    /**
     * Creates a new dynamic component state saver from the given component.
     *
     * @param context the FacesContext
     * @param component the component whose state should be saved
     */
    public DynamicComponentStateSaver(FacesContext context, UIComponent component) {
        this.componentClassName = component.getClass().getName();
        this.savedState = component.saveState(context);
        this.componentAddedDynamically = true;
    }

    public String getComponentClassName() {
        return componentClassName;
    }

    public void setComponentClassName(String componentClassName) {
        this.componentClassName = componentClassName;
    }

    public Object getSavedState() {
        return savedState;
    }

    public void setSavedState(Object savedState) {
        this.savedState = savedState;
    }

    public boolean isComponentAddedDynamically() {
        return componentAddedDynamically;
    }

    public void setComponentAddedDynamically(boolean componentAddedDynamically) {
        this.componentAddedDynamically = componentAddedDynamically;
    }

    /**
     * Restores a component from this saved state by reconstructing the component
     * and restoring its state.
     *
     * @param context the FacesContext
     * @return the reconstructed component
     * @throws FacesException if the component class cannot be instantiated
     */
    public UIComponent restore(FacesContext context) {
        try {
            Class<?> componentClass = Class.forName(componentClassName);
            UIComponent component = (UIComponent) componentClass.getDeclaredConstructor().newInstance();
            component.restoreState(context, savedState);
            return component;
        } catch (ClassNotFoundException | InstantiationException | IllegalAccessException | 
                 NoSuchMethodException | java.lang.reflect.InvocationTargetException e) {
            throw new jakarta.faces.FacesException(
                "Unable to restore dynamically-added component of class " + componentClassName, e);
        }
    }

    @Override
    public String toString() {
        return "DynamicComponentStateSaver{" +
                "componentClassName='" + componentClassName + '\'' +
                ", componentAddedDynamically=" + componentAddedDynamically +
                '}';
    }
}
