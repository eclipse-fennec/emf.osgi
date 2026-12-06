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

import java.util.Map;

import org.eclipse.emf.ecore.EValidator.ValidationDelegate;
import org.eclipse.emf.ecore.EValidator.ValidationDelegate.Descriptor;
import org.eclipse.emf.ecore.EValidator.ValidationDelegate.Registry;
import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.osgi.annotation.versioning.ProviderType;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;

/**
 * Whiteboard populator that registers {@link ValidationDelegate} and
 * {@link Descriptor} services into the global {@link Registry#INSTANCE}.
 * <p>
 * Services must carry service properties
 * {@code emf.configuratorType = VALIDATION_DELEGATE} and an {@code emf.configuratorName}
 * matching the delegate URI (e.g. {@code "http://www.eclipse.org/emf/2002/Ecore/OCL"}).
 * <p>
 * If several services claim the same URI, the highest {@code service.ranking} wins, on a tie the
 * lowest {@code service.id}. The registered URIs are listed in the property
 * {@value EMFNamespaces#EMF_VALIDATION_DELEGATE} of the delegates condition
 * ({@value EMFNamespaces#DELEGATES_CONDITION_ID}).
 *
 * @author Mark Hoffmann
 * @since 20.02.2026
 * @see org.eclipse.fennec.emf.osgi.annotation.ConfiguratorType#VALIDATION_DELEGATE
 */
@Component(name = DefaultValidationDelegateRegistryComponent.NAME)
@ProviderType
public class DefaultValidationDelegateRegistryComponent {

	public static final String NAME = "DefaultValidationDelegateRegistry";
	public static final String TARGET = "(" + EMFNamespaces.EMF_CONFIGURATOR_TYPE + "=VALIDATION_DELEGATE)";

	private final DelegateRegistryEntries entries;

	/**
	 * Creates a new instance.
	 * @param condition the updater of the delegates condition
	 */
	@Activate
	public DefaultValidationDelegateRegistryComponent(@Reference(name = "delegateCondition") DelegateConditionUpdater condition) {
		entries = new DelegateRegistryEntries(Registry.INSTANCE, EMFNamespaces.EMF_VALIDATION_DELEGATE, condition,
				"validation delegate");
	}

	@Reference(policy = ReferencePolicy.DYNAMIC, cardinality = ReferenceCardinality.MULTIPLE, target = TARGET,
			unbind = "removeValidationDelegate", updated = "updatedValidationDelegate")
	public void addValidationDelegate(ValidationDelegate delegate, Map<String, Object> properties) {
		entries.bind(delegate, properties);
	}

	public void updatedValidationDelegate(ValidationDelegate delegate, Map<String, Object> properties) {
		entries.bind(delegate, properties);
	}

	public void removeValidationDelegate(ValidationDelegate delegate, Map<String, Object> properties) {
		entries.unbind(properties);
	}

	@Reference(policy = ReferencePolicy.DYNAMIC, cardinality = ReferenceCardinality.MULTIPLE, target = TARGET,
			unbind = "removeValidationDelegateDescriptor", updated = "updatedValidationDelegateDescriptor")
	public void addValidationDelegateDescriptor(Descriptor descriptor, Map<String, Object> properties) {
		entries.bind(descriptor, properties);
	}

	public void updatedValidationDelegateDescriptor(Descriptor descriptor, Map<String, Object> properties) {
		entries.bind(descriptor, properties);
	}

	public void removeValidationDelegateDescriptor(Descriptor descriptor, Map<String, Object> properties) {
		entries.unbind(properties);
	}
}
