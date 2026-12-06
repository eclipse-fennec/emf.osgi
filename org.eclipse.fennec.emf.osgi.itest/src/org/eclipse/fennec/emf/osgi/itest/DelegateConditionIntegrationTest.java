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
package org.eclipse.fennec.emf.osgi.itest;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.EValidator;
import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.condition.Condition;
import org.osgi.test.common.annotation.InjectBundleContext;
import org.osgi.test.common.dictionary.Dictionaries;
import org.osgi.test.junit5.context.BundleContextExtension;

/**
 * Integration tests for the delegates condition ({@link EMFNamespaces#DELEGATES_CONDITION_ID}): a
 * consumer that targets the condition sees the delegate in EMF's registry when the condition starts to
 * match, and still sees it when the condition stops matching.
 */
@ExtendWith(BundleContextExtension.class)
public class DelegateConditionIntegrationTest {

	private static final String DELEGATE_URI = "http://example.org/test/condition";

	@InjectBundleContext
	BundleContext bc;

	@Test
	void conditionIsRegisteredFromStart() throws Exception {
		ServiceReference<?>[] references = bc.getServiceReferences(Condition.class.getName(),
				"(" + Condition.CONDITION_ID + "=" + EMFNamespaces.DELEGATES_CONDITION_ID + ")");
		assertThat(references).hasSize(1);
		assertThat(references[0].getProperty(EMFNamespaces.EMF_VALIDATION_DELEGATE)).isInstanceOf(String[].class);
		assertThat(references[0].getProperty(EMFNamespaces.EMF_SETTING_DELEGATE)).isInstanceOf(String[].class);
		assertThat(references[0].getProperty(EMFNamespaces.EMF_INVOCATION_DELEGATE)).isInstanceOf(String[].class);
		assertThat(references[0].getProperty(EMFNamespaces.EMF_CONVERSION_DELEGATE)).isInstanceOf(String[].class);
	}

	@Test
	void validationDelegateIsInRegistryWhileConditionMatches() throws Exception {
		String filter = "(&(" + Condition.CONDITION_ID + "=" + EMFNamespaces.DELEGATES_CONDITION_ID + ")("
				+ EMFNamespaces.EMF_VALIDATION_DELEGATE + "=" + DELEGATE_URI + "))";
		List<String> violations = new CopyOnWriteArrayList<>();
		CountDownLatch matched = new CountDownLatch(1);
		CountDownLatch unmatched = new CountDownLatch(1);
		ServiceListener listener = event -> {
			boolean inRegistry = EValidator.ValidationDelegate.Registry.INSTANCE.containsKey(DELEGATE_URI);
			switch (event.getType()) {
			case ServiceEvent.REGISTERED, ServiceEvent.MODIFIED -> {
				if (!inRegistry) {
					violations.add("condition matched before the delegate was in the registry");
				}
				matched.countDown();
			}
			case ServiceEvent.MODIFIED_ENDMATCH, ServiceEvent.UNREGISTERING -> {
				if (!inRegistry) {
					violations.add("condition stopped matching after the delegate left the registry");
				}
				unmatched.countDown();
			}
			default -> { /* nothing */ }
			}
		};
		bc.addServiceListener(listener, filter);
		ServiceRegistration<?> reg = null;
		try {
			reg = bc.registerService(EValidator.ValidationDelegate.class,
					new EMFDelegateRegistryWhiteboardTest.NoOpValidationDelegate(),
					Dictionaries.dictionaryOf(EMFNamespaces.EMF_CONFIGURATOR_TYPE, "VALIDATION_DELEGATE",
							EMFNamespaces.EMF_CONFIGURATOR_NAME, DELEGATE_URI));
			assertThat(matched.await(5, TimeUnit.SECONDS)).isTrue();

			reg.unregister();
			reg = null;
			assertThat(unmatched.await(5, TimeUnit.SECONDS)).isTrue();
			assertThat(EValidator.ValidationDelegate.Registry.INSTANCE.containsKey(DELEGATE_URI)).isFalse();
		} finally {
			bc.removeServiceListener(listener);
			if (reg != null) {
				reg.unregister();
			}
		}
		assertThat(violations).isEmpty();
	}

	@Test
	void conditionListsDelegateKindsSeparately() throws Exception {
		ServiceRegistration<?> reg = bc.registerService(EStructuralFeature.Internal.SettingDelegate.Factory.class,
				(EStructuralFeature.Internal.SettingDelegate.Factory) feature -> null,
				Dictionaries.dictionaryOf(EMFNamespaces.EMF_CONFIGURATOR_TYPE, "SETTING_DELEGATE_FACTORY",
						EMFNamespaces.EMF_CONFIGURATOR_NAME, DELEGATE_URI));
		try {
			String settingFilter = "(&(" + Condition.CONDITION_ID + "=" + EMFNamespaces.DELEGATES_CONDITION_ID
					+ ")(" + EMFNamespaces.EMF_SETTING_DELEGATE + "=" + DELEGATE_URI + "))";
			String validationFilter = "(&(" + Condition.CONDITION_ID + "=" + EMFNamespaces.DELEGATES_CONDITION_ID
					+ ")(" + EMFNamespaces.EMF_VALIDATION_DELEGATE + "=" + DELEGATE_URI + "))";
			assertThat(bc.getServiceReferences(Condition.class.getName(), settingFilter)).hasSize(1);
			assertThat(bc.getServiceReferences(Condition.class.getName(), validationFilter)).isNull();
		} finally {
			reg.unregister();
		}
	}
}
