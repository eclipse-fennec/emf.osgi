/********************************************************************
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Data In Motion Consulting - initial implementation
 ********************************************************************/
package org.eclipse.fennec.emf.osgi.components;

import static java.util.Objects.requireNonNull;

import java.util.Collection;
import java.util.Dictionary;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.logging.Logger;

import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.condition.Condition;

/**
 * Owns the delegates condition ({@link EMFNamespaces#DELEGATES_CONDITION_ID}). It registers the
 * condition on activation with empty lists and lets the four delegate whiteboards set their property
 * through {@link DelegateConditionUpdater}.
 * <p>
 * The whiteboards may call concurrently. State and {@link ServiceRegistration#setProperties} are
 * guarded by one lock, so the condition is always set from the latest state and an older state can
 * never overwrite a newer one. {@code setProperties} delivers its service event synchronously, so
 * components that depend on the condition are (de)activated while the lock is held. Such a component
 * must not wait in its activation for another thread that binds or unbinds a delegate.
 *
 * @author Mark Hoffmann
 * @since 06.12.2026
 */
@Component(name = DelegateConditionComponent.NAME, service = DelegateConditionUpdater.class)
public class DelegateConditionComponent implements DelegateConditionUpdater {

	private static final Logger LOG = Logger.getLogger(DelegateConditionComponent.class.getName());

	public static final String NAME = "DefaultDelegateCondition";

	/** The condition properties, one per delegate kind */
	static final List<String> PROPERTIES = List.of(EMFNamespaces.EMF_VALIDATION_DELEGATE,
			EMFNamespaces.EMF_SETTING_DELEGATE, EMFNamespaces.EMF_INVOCATION_DELEGATE,
			EMFNamespaces.EMF_CONVERSION_DELEGATE);

	private final Object lock = new Object();
	private final Map<String, String[]> names = new HashMap<>();
	private ServiceRegistration<Condition> registration;

	/**
	 * Registers the condition with the names known so far.
	 * @param ctx the bundle context
	 */
	@Activate
	public void activate(BundleContext ctx) {
		requireNonNull(ctx);
		synchronized (lock) {
			registration = ctx.registerService(Condition.class, Condition.INSTANCE, conditionProperties());
		}
	}

	/**
	 * Unregisters the condition.
	 */
	@Deactivate
	public void deactivate() {
		synchronized (lock) {
			if (registration != null) {
				try {
					registration.unregister();
				} catch (IllegalStateException e) {
					// already unregistered, e.g. the bundle is stopping
				}
				registration = null;
			}
		}
	}

	@Override
	public void update(String property, Collection<String> delegateNames) {
		requireNonNull(property);
		requireNonNull(delegateNames);
		if (!PROPERTIES.contains(property)) {
			throw new IllegalArgumentException("Unknown delegates condition property: " + property);
		}
		synchronized (lock) {
			names.put(property, new TreeSet<>(delegateNames).toArray(String[]::new));
			if (registration != null) {
				try {
					registration.setProperties(conditionProperties());
				} catch (IllegalStateException e) {
					LOG.fine(() -> "The delegates condition is already unregistered, ignoring an update of " + property);
				}
			}
		}
	}

	private Dictionary<String, Object> conditionProperties() {
		Dictionary<String, Object> properties = new Hashtable<>();
		properties.put(Condition.CONDITION_ID, EMFNamespaces.DELEGATES_CONDITION_ID);
		PROPERTIES.forEach(p -> properties.put(p, names.getOrDefault(p, new String[0]).clone()));
		return properties;
	}
}
