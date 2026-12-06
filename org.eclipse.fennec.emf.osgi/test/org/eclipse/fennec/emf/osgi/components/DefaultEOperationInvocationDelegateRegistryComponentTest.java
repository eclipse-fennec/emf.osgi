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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.ecore.EOperation.Internal.InvocationDelegate.Factory;
import org.eclipse.emf.ecore.EOperation.Internal.InvocationDelegate.Factory.Descriptor;
import org.eclipse.emf.ecore.EOperation.Internal.InvocationDelegate.Factory.Registry;
import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.framework.Constants;

/**
 * Tests for {@link DefaultEOperationInvocationDelegateRegistryComponent}.
 */
@ExtendWith(MockitoExtension.class)
class DefaultEOperationInvocationDelegateRegistryComponentTest {

	private static final String DELEGATE_URI = "http://example.org/test/invocation";

	private DefaultEOperationInvocationDelegateRegistryComponent component;
	private RecordingDelegateConditionUpdater condition;

	@Mock
	private Factory factory;

	@Mock
	private Factory anotherFactory;

	@Mock
	private Descriptor descriptor;

	@BeforeEach
	void setUp() {
		condition = new RecordingDelegateConditionUpdater(Registry.INSTANCE);
		component = new DefaultEOperationInvocationDelegateRegistryComponent(condition);
	}

	@AfterEach
	void tearDown() {
		Registry.INSTANCE.remove(DELEGATE_URI);
		assertEquals(List.of(), condition.violations());
	}

	private static Map<String, Object> properties(long serviceId, int ranking) {
		return Map.of(EMFNamespaces.EMF_CONFIGURATOR_NAME, DELEGATE_URI, Constants.SERVICE_ID, serviceId,
				Constants.SERVICE_RANKING, ranking);
	}

	@Test
	void addRegistersInGlobalRegistryAndCondition() {
		component.addOperationInvocationDelegateFactory(factory, properties(1, 0));

		assertSame(factory, Registry.INSTANCE.get(DELEGATE_URI));
		assertEquals(Set.of(DELEGATE_URI), condition.names(EMFNamespaces.EMF_INVOCATION_DELEGATE));
	}

	@Test
	void removeUnregistersFromGlobalRegistryAndCondition() {
		component.addOperationInvocationDelegateFactory(factory, properties(1, 0));
		component.removeOperationInvocationDelegateFactory(factory, properties(1, 0));

		assertNull(Registry.INSTANCE.get(DELEGATE_URI));
		assertEquals(Set.of(), condition.names(EMFNamespaces.EMF_INVOCATION_DELEGATE));
	}

	@Test
	void higherRankingWinsAndRunnerUpReturns() {
		component.addOperationInvocationDelegateFactory(factory, properties(1, 0));
		component.addOperationInvocationDelegateFactory(anotherFactory, properties(2, 10));
		assertSame(anotherFactory, Registry.INSTANCE.get(DELEGATE_URI));

		component.removeOperationInvocationDelegateFactory(anotherFactory, properties(2, 10));
		assertSame(factory, Registry.INSTANCE.get(DELEGATE_URI));
		assertEquals(Set.of(DELEGATE_URI), condition.names(EMFNamespaces.EMF_INVOCATION_DELEGATE));
	}

	@Test
	void removingTheLoserKeepsTheWinner() {
		component.addOperationInvocationDelegateFactory(factory, properties(1, 0));
		component.addOperationInvocationDelegateFactory(anotherFactory, properties(2, 10));

		component.removeOperationInvocationDelegateFactory(factory, properties(1, 0));
		assertSame(anotherFactory, Registry.INSTANCE.get(DELEGATE_URI));
	}

	@Test
	void updatedRankingChangesTheWinner() {
		component.addOperationInvocationDelegateFactory(factory, properties(1, 0));
		component.addOperationInvocationDelegateFactory(anotherFactory, properties(2, 0));
		assertSame(factory, Registry.INSTANCE.get(DELEGATE_URI));

		component.updatedOperationInvocationDelegateFactory(anotherFactory, properties(2, 10));
		assertSame(anotherFactory, Registry.INSTANCE.get(DELEGATE_URI));
	}

	// EMF delegate registries resolve a Descriptor in get(); a mocked descriptor returns null,
	// so containsKey is used for descriptors.

	@Test
	void descriptorRegistersAndUnregisters() {
		component.addOperationInvocationDelegateDescriptor(descriptor, properties(1, 0));
		assertTrue(Registry.INSTANCE.containsKey(DELEGATE_URI));
		assertEquals(Set.of(DELEGATE_URI), condition.names(EMFNamespaces.EMF_INVOCATION_DELEGATE));

		component.removeOperationInvocationDelegateDescriptor(descriptor, properties(1, 0));
		assertFalse(Registry.INSTANCE.containsKey(DELEGATE_URI));
		assertEquals(Set.of(), condition.names(EMFNamespaces.EMF_INVOCATION_DELEGATE));
	}

	@Test
	void delegateAndDescriptorShareRegistryKey() {
		component.addOperationInvocationDelegateFactory(factory, properties(1, 0));
		component.addOperationInvocationDelegateDescriptor(descriptor, properties(2, 0));
		component.removeOperationInvocationDelegateFactory(factory, properties(1, 0));

		assertTrue(Registry.INSTANCE.containsKey(DELEGATE_URI));
		assertEquals(Set.of(DELEGATE_URI), condition.names(EMFNamespaces.EMF_INVOCATION_DELEGATE));
	}
}
