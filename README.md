# JSF VSS (View State Serialization)

This library provides a lightweight utility to save and restore JSF component tree state, including dynamic component add/remove actions, without depending on Mojarra internals.

## Purpose

Use this library when you need to:
- Save a JSF component subtree state outside ResponseStateManager
- Restore state later on a newly built tree
- Replay dynamic component add/remove operations that happened after buildView

## Dependencies

Compile dependency:
- jakarta.faces-api 4.0.1

No org.glassfish.mojarra imports are required in library code.

## Main API

Main utility class:
- io.github.xqvier.jsfvss.ViewStateSerializationUtils

Methods:
- save(FacesContext context, UIComponent root): Serializable
- restore(FacesContext context, UIComponent root, Object state): void

## Dynamic Action Tracking

Dynamic actions are tracked by io.github.xqvier.jsfvss.util.DynamicActionTracker.

The tracker is event-driven and must be wired using faces-config.xml system-event-listener entries.

### faces-config.xml setup

Register the same listener class for both events:

```xml
<application>
    <system-event-listener>
        <system-event-listener-class>io.github.xqvier.jsfvss.util.DynamicActionTracker</system-event-listener-class>
        <system-event-class>jakarta.faces.event.PostAddToViewEvent</system-event-class>
        <source-class>jakarta.faces.component.UIComponent</source-class>
    </system-event-listener>

    <system-event-listener>
        <system-event-listener-class>io.github.xqvier.jsfvss.util.DynamicActionTracker</system-event-listener-class>
        <system-event-class>jakarta.faces.event.PreRemoveFromViewEvent</system-event-class>
        <source-class>jakarta.faces.component.UIComponent</source-class>
    </system-event-listener>
</application>
```

## BuildView Filtering

To match JSF partial-state behavior, the tracker does not record baseline buildView events.
Only post-build, programmatic component modifications are recorded.

Current gating logic uses only JSF API-visible signals:
- request attribute jakarta.faces.IS_BUILDING_INITIAL_STATE
- parent is in view
- parent initial state marked

## Save/Restore Example

```java
import java.io.Serializable;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.FacesContext;
import io.github.xqvier.jsfvss.ViewStateSerializationUtils;

FacesContext context = FacesContext.getCurrentInstance();
UIViewRoot viewRoot = context.getViewRoot();

Serializable state = ViewStateSerializationUtils.save(context, viewRoot);

// ... later on a fresh viewRoot built by buildView
ViewStateSerializationUtils.restore(context, viewRoot, state);
```

## State Shape

The library returns a serializable state object containing:
- component state map keyed by clientId
- pruned dynamic action list (ADD/REMOVE)

Dynamic components are saved with class name + saved state so they can be reconstructed during restore.

## Notes

- root can be UIViewRoot or any UIComponent subtree root
- transient components are ignored
- dynamic action replay uses a clientId index to avoid O(n^2) lookup behavior

## License

This project is dual-licensed under:

- [Eclipse Public License v. 2.0](https://www.eclipse.org/legal/epl-2.0/)
- [GNU General Public License, version 2 with the GNU Classpath Exception](https://www.gnu.org/software/classpath/license.html)

`SPDX-License-Identifier: EPL-2.0 OR GPL-2.0 WITH Classpath-exception-2.0`

See [LICENSE.md](LICENSE.md) for the full license text and [NOTICE.md](NOTICE.md) for attribution details.

## Attribution

Portions of this code are derived from the [Eclipse Mojarra](https://github.com/eclipse-ee4j/mojarra) project, Copyright (c) Oracle and/or its affiliates and other contributors, and are redistributed here under the same EPL 2.0 / GPL 2.0 + Classpath Exception terms.
