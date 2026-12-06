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
package org.eclipse.fennec.emf.osgi.constants;

import org.eclipse.fennec.emf.osgi.annotation.EMFModel;

/**
 * 
 * @author Juergen Albert
 * @since 9 Feb 2018
 */
public class EMFNamespaces {
	
	private EMFNamespaces() {
	}

	public static final String EMF_NAMESPACE = "emf.core"; //$NON-NLS-1$
	// Attribute PREFIX for the different configurators and capability namespace
	public static final String EMF_CONFIGURATOR_NAMESPACE = "emf.configurator"; //$NON-NLS-1$

	/**
	 * {@code osgi.condition.id} of the {@link org.osgi.service.condition.Condition}
	 * that is only published when the runtime is Java 24 or higher - the JDK
	 * versions where the {@code jdk.xml.*} JAXP processing-limit defaults were
	 * tightened (see <a href="https://bugs.openjdk.org/browse/JDK-8343006">JDK-8343006</a>).
	 * Components that should only exist on such a runtime can require it via the
	 * target filter {@code (osgi.condition.id=fennec.emf.runtime.java24plus)}.
	 */
	public static final String RUNTIME_JAVA_24_PLUS_CONDITION_ID = "fennec.emf.runtime.java24plus"; //$NON-NLS-1$

	/**
	 * {@code osgi.condition.id} of the {@link org.osgi.service.condition.Condition} that lists the
	 * delegates the delegate whiteboards have put into EMF's global delegate registries. It is
	 * registered from start on, with empty lists. A delegate URI appears in its list only after the
	 * delegate is in the registry, and leaves the list before the delegate leaves the registry.
	 * <p>
	 * A component that needs a delegate binds the condition with a target such as
	 * {@code (&(osgi.condition.id=org.eclipse.fennec.emf.osgi.delegates)(emf.validation.delegate=<uri>))}.
	 *
	 * @see #EMF_VALIDATION_DELEGATE
	 * @see #EMF_SETTING_DELEGATE
	 * @see #EMF_INVOCATION_DELEGATE
	 * @see #EMF_CONVERSION_DELEGATE
	 */
	public static final String DELEGATES_CONDITION_ID = "org.eclipse.fennec.emf.osgi.delegates"; //$NON-NLS-1$
	/** Delegates condition property (String+): URIs of the registered validation delegates */
	public static final String EMF_VALIDATION_DELEGATE = "emf.validation.delegate"; //$NON-NLS-1$
	/** Delegates condition property (String+): URIs of the registered setting delegate factories */
	public static final String EMF_SETTING_DELEGATE = "emf.setting.delegate"; //$NON-NLS-1$
	/** Delegates condition property (String+): URIs of the registered operation invocation delegate factories */
	public static final String EMF_INVOCATION_DELEGATE = "emf.invocation.delegate"; //$NON-NLS-1$
	/** Delegates condition property (String+): URIs of the registered conversion delegate factories */
	public static final String EMF_CONVERSION_DELEGATE = "emf.conversion.delegate"; //$NON-NLS-1$

	/**
	 * Attribute name constants for {@link EMFConfigurator} annotation
	 */

//	public static final String EMF_CONFIGURATOR_PREFIX = EMF_CONFIGURATOR_NAMESPACE + "."; //$NON-NLS-1$
//	public static final String EMF_RESOURCE_FACTORY_CONFIGURATOR_NAME = EMF_CONFIGURATOR_PREFIX + "resourceFactory"; //$NON-NLS-1$
	
	/**
	 * Attribute name constants for {@link EMFModel} annotation.
	 * They provide additional information about a model, through EPackages our also ResourceFactories or configurators
	 */
	// Attribute PREFIX for the EMF models and confiogurators
	public static final String EMF_PREFIX = "emf.";
	// Attribute name constants for {@link EMFConfigurator} annotation
	public static final String EMF_CONFIGURATOR_TYPE = EMF_PREFIX + "configuratorType"; //$NON-NLS-1$
	public static final String EMF_CONFIGURATOR_NAME = EMF_PREFIX + "configuratorName"; //$NON-NLS-1$
	// Attribute PREFIX for the EMF model
//	public static final String EMF_MODEL_PREFIX = "emf.model.";
	// Attribute name for the EMF model name
	public static final String EMF_NAME = EMF_PREFIX + "name";
	// The Scope to target a specific EPackage Registry
	public static final String EMF_MODEL_SCOPE = EMF_PREFIX + "model.scope";
	public static final String EMF_MODEL_SCOPE_STATIC = "static";
	public static final String EMF_MODEL_SCOPE_GENERATED = "generated";
	public static final String EMF_MODEL_SCOPE_RESOURCE_SET = "resourceset";
	// Attribute name for the EMF model name
	public static final String EMF_MODEL_REGISTRATION = EMF_PREFIX + "registration";
	// Attribute name for the EMF model namespace
	public static final String EMF_MODEL_NSURI = EMF_PREFIX + "nsURI";
	// Attribute name for the EMF model content type
	public static final String EMF_MODEL_CONTENT_TYPE = EMF_PREFIX + "contentType";
	// Attribute name for the EMF model protocol
	public static final String EMF_MODEL_PROTOCOL = EMF_PREFIX + "protocol";
	// Attribute name for the EMF model file extension
	public static final String EMF_MODEL_FILE_EXT = EMF_PREFIX + "fileExtension";
	// Attribute name for the EMF model version
	public static final String EMF_MODEL_VERSION = EMF_PREFIX + "version";
	// Attribute name for the canonical, content-derived model-version fingerprint.
	// Computed at registration time, never adopted from an incoming property.
	public static final String EMF_MODEL_FINGERPRINT = EMF_PREFIX + "fingerprint";
	// Attribute name for the EMF model feature
	public static final String EMF_MODEL_FEATURE = EMF_PREFIX + "feature";
	// Attribute name for the EMF dynamic model configurator ecore path '<bsn>:(<version>)/(<path>)/<file>.ecore'
	public static final String EMF_MODEL_DYNAMIC_URI = EMF_PREFIX + "dynamicEcoreUri";
	
	/**
	 * Constants for the isolated configurable resource set factory
	 */
	// property name for the resource set factory name
	public static final String PROP_RESOURCE_SET_FACTORY_NAME = "rsf.name";
	// property name for the resource set factory model target filter
	public static final String PROP_MODEL_TARGET_FILTER = "rsf.model.target.filter";

	// Capability property advertised on the ResourceSetFactory/ResourceSet services when the REST
	// URI handler is configured with a non-empty host whitelist, i.e. when the ResourceSet is able
	// to resolve http(s) URIs. Absent when http(s) resolution is blocked (the secure default).
	// Consumers may filter with @Reference(target="(emf.uri.handler.http=true)").
	public static final String PROP_URI_HANDLER_HTTP = EMF_PREFIX + "uri.handler.http";
	
	// Configuration pid for the EPackage registry 
	public static final String EPACKAGE_REGISTRY_CONFIG_NAME = "EPackageRegistry";
	// Configuration pid for the ResourceFactory registry 
	public static final String RESOURCE_FACTORY_CONFIG_NAME = "ResourceFactoryRegistry";
	// Configuration pid for the ResourceSetFactory registry 
	public static final String RESOURCE_SET_FACTORY_CONFIG_NAME = "ResourceSetFactory";
	// Configuration pid for the isolated ResourceSetFactrory configuration component 
	public static final String ISOLATED_RESOURCE_SET_FACTORY_CONFIG_NAME = "IsolatedResourceSetFactory";
	// Configuration pid for the dynamic EPackage and ResourceFactory configurator registry 
	public static final String DYNAMIC_MODEL_CONFIGURATOR_CONFIG_NAME = "DynamicModelConfigurator";
	// Configuration target filter property for the EPackage registry 
	public static final String EPACKAGE_REGISTRY_TARGET = "ePackageRegistry.target";
	// Configuration target filter property for the ResourceFactory registry 
	public static final String RESOURCE_FACTORY_REGISTRY_TARGET = "resourceFactoryRegistry.target";
	// Configuration target filter property for the EPackage configurators 
	public static final String EPACKAGE_TARGET = "ePackageConfigurator.target";
	// Configuration target filter property for the ResourceFactory configurators 
	public static final String RESOURCE_FACTORY_TARGET = "resourceFactoryConfigurator.target";
	
	// Name for the EMF ecore model extender
	public static final String EMF_MODEL_EXTENDER_NAME = "emf.model";
	// Requirement property for model paths
	public static final String EMF_MODEL_EXTENDER_PROP_MODELS_NAME = "models";
	// Default model path to look into
	public static final String EMF_MODEL_EXTENDER_DEFAULT_PATH = "model";
	
	// Types for the EMF model registration information
	// The registration happened with generated code / a provided bundle
	public static final String MODEL_REGISTRATION_PROVIDED = "provided";
	// The registration happened for internal purposes
	public static final String MODEL_REGISTRATION_INTERNAL = "internal";
	// The dynamic package loading was used to register the EPackage
	public static final String MODEL_REGISTRATION_DYNAMIC = "dynamic";
	// The model extender was used to register the EPackage
	public static final String MODEL_REGISTRATION_EXTENDER = "extender";
	
}
