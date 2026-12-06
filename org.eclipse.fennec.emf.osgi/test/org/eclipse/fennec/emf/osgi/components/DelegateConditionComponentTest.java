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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Dictionary;
import java.util.List;

import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.condition.Condition;

/**
 * Tests for {@link DelegateConditionComponent}.
 */
@ExtendWith(MockitoExtension.class)
class DelegateConditionComponentTest {

	@Mock
	private BundleContext ctx;

	@Mock
	private ServiceRegistration<Condition> registration;

	@Captor
	private ArgumentCaptor<Dictionary<String, Object>> propertiesCaptor;

	private DelegateConditionComponent component;

	@BeforeEach
	void setUp() {
		component = new DelegateConditionComponent();
	}

	private void activate() {
		when(ctx.registerService(eq(Condition.class), same(Condition.INSTANCE), propertiesCaptor.capture()))
				.thenReturn(registration);
		component.activate(ctx);
	}

	@Test
	void registersWithEmptyLists() {
		activate();

		Dictionary<String, Object> properties = propertiesCaptor.getValue();
		assertEquals(EMFNamespaces.DELEGATES_CONDITION_ID, properties.get(Condition.CONDITION_ID));
		for (String property : DelegateConditionComponent.PROPERTIES) {
			assertArrayEquals(new String[0], (String[]) properties.get(property));
		}
	}

	@Test
	void namesBeforeActivationAreRegistered() {
		component.update(EMFNamespaces.EMF_SETTING_DELEGATE, List.of("b", "a"));
		activate();

		assertArrayEquals(new String[] { "a", "b" },
				(String[]) propertiesCaptor.getValue().get(EMFNamespaces.EMF_SETTING_DELEGATE));
	}

	@Test
	void updateSetsPropertiesAndKeepsOtherKinds() {
		activate();
		component.update(EMFNamespaces.EMF_VALIDATION_DELEGATE, List.of("v"));
		component.update(EMFNamespaces.EMF_CONVERSION_DELEGATE, List.of("c"));

		verify(registration, times(2)).setProperties(propertiesCaptor.capture());
		Dictionary<String, Object> properties = propertiesCaptor.getValue();
		assertEquals(EMFNamespaces.DELEGATES_CONDITION_ID, properties.get(Condition.CONDITION_ID));
		assertArrayEquals(new String[] { "v" }, (String[]) properties.get(EMFNamespaces.EMF_VALIDATION_DELEGATE));
		assertArrayEquals(new String[] { "c" }, (String[]) properties.get(EMFNamespaces.EMF_CONVERSION_DELEGATE));
		assertArrayEquals(new String[0], (String[]) properties.get(EMFNamespaces.EMF_INVOCATION_DELEGATE));
	}

	@Test
	void unknownPropertyIsRejected() {
		List<String> names = List.of("x");
		assertThrows(IllegalArgumentException.class, () -> component.update("emf.unknown.delegate", names));
	}

	@Test
	void deactivateUnregistersAndLaterUpdatesAreIgnored() {
		activate();
		component.deactivate();
		component.update(EMFNamespaces.EMF_VALIDATION_DELEGATE, List.of("v"));

		verify(registration).unregister();
		verify(registration, never()).setProperties(any());
	}

	@Test
	void updateAfterExternalUnregisterDoesNotFail() {
		activate();
		doThrow(IllegalStateException.class).when(registration).setProperties(any());

		component.update(EMFNamespaces.EMF_VALIDATION_DELEGATE, List.of("v"));
		doThrow(IllegalStateException.class).when(registration).unregister();
		component.deactivate();
	}
}
