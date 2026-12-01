/*
 * SPDX-FileCopyrightText: 2001 FAO-UN and others <geonetwork@osgeo.org>
 * SPDX-License-Identifier: GPL-2.0-or-later
 */

package org.geonetwork.config;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * URL-level security permits everything (see {@link WebSecurityConfiguration}), so every controller handler must
 * declare its access rule with {@code @PreAuthorize}, on the method or the class. Public endpoints use
 * {@code @PreAuthorize("permitAll")}.
 */
class PreAuthorizeCoverageTest {

    @Test
    void every_controller_handler_has_preauthorize() throws ClassNotFoundException {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));

        Set<String> missing = new TreeSet<>();
        List<String> scanned = new ArrayList<>();
        for (BeanDefinition bd : scanner.findCandidateComponents("org.geonetwork")) {
            Class<?> type = ClassUtils.forName(bd.getBeanClassName(), getClass().getClassLoader());
            scanned.add(type.getName());
            boolean classSecured = AnnotatedElementUtils.hasAnnotation(type, PreAuthorize.class);

            for (Method method :
                    ReflectionUtils.getUniqueDeclaredMethods(type, ReflectionUtils.USER_DECLARED_METHODS)) {
                // "find" semantics also look at interfaces, e.g. generated OpenAPI interfaces
                if (!AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)) {
                    continue;
                }
                if (!classSecured && !AnnotatedElementUtils.hasAnnotation(method, PreAuthorize.class)) {
                    missing.add(type.getName() + "#" + method.getName());
                }
            }
        }

        assertTrue(!scanned.isEmpty(), "No controllers found, check the scanned package");

        assertTrue(
                missing.isEmpty(),
                "Controller handlers without @PreAuthorize (use @PreAuthorize(\"permitAll\") for public ones):\n  "
                        + String.join("\n  ", missing));
    }
}
