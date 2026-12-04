/*
 * Copyright contributors to the Galasa project
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package dev.galasa.gradle.testcatalog;

import javax.inject.Inject;

import org.gradle.api.model.ObjectFactory;

/**
 * @deprecated
 * This extension only configured the 'deploytestcat' task, which was removed in version 2.0.0, so the values
 * set here are no longer used. It is retained so that existing builds which still contain a
 * 'deployTestCatalog' block continue to configure, and will be removed in a future release.
 * Consider using the 'galasactl' tool to update the 'location' value of your Galasa Ecosystem stream to
 * refer directly to the URL the test catalog file has on your published maven repository.
 */
@Deprecated(since="2.0.0", forRemoval=true)
public class DeployTestCatalogExtension {
    
    @Inject
    public DeployTestCatalogExtension(ObjectFactory objectFactory) {
    }

    public String bootstrap;
    public String stream;
    public String token;
    
    public void setStream(String stream) {
        this.stream = stream;
    }
    
    public void setBootstrap(String bootstrap) {
        this.bootstrap = bootstrap;
    }

    public void setToken(String galasaToken) {
        this.token = galasaToken;
        if (this.token!=null) {
            this.token = this.token.trim();
        }
    }

    public String getToken() {
        String token = this.token;
        return token;
    }
    
}
