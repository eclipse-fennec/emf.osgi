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

import java.util.Collection;

import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;

/**
 * Internal service through which the four delegate whiteboards publish the delegate URIs they have
 * put into EMF's registries as properties of the one delegates condition
 * ({@link EMFNamespaces#DELEGATES_CONDITION_ID}).
 * <p>
 * Callers update the condition only after the registry holds the delegate, and remove a name from the
 * condition before the registry drops the delegate.
 *
 * @author Mark Hoffmann
 * @since 06.12.2026
 */
public interface DelegateConditionUpdater {

	/**
	 * Replaces the names published under one condition property.
	 * @param property one of {@link EMFNamespaces#EMF_VALIDATION_DELEGATE},
	 *        {@link EMFNamespaces#EMF_SETTING_DELEGATE}, {@link EMFNamespaces#EMF_INVOCATION_DELEGATE} or
	 *        {@link EMFNamespaces#EMF_CONVERSION_DELEGATE}
	 * @param names all delegate URIs currently registered for that kind, must not be <code>null</code>
	 */
	void update(String property, Collection<String> names);

}
