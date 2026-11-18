package com.yunect.devflow.module.api;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class ModuleAssemblyValidator {

    public AssemblyPlan validate(Collection<ModuleDescriptor> descriptors) {
        Objects.requireNonNull(descriptors, "descriptors must not be null");
        var modules = indexModules(descriptors);
        verifyRequirements(modules);

        var states = new HashMap<String, VisitState>();
        var path = new ArrayDeque<String>();
        var order = new ArrayList<String>();
        modules.keySet().stream().sorted().forEach(id -> visit(id, modules, states, path, order));
        return new AssemblyPlan(order);
    }

    private static Map<String, ModuleDescriptor> indexModules(Collection<ModuleDescriptor> descriptors) {
        var modules = new LinkedHashMap<String, ModuleDescriptor>();
        for (var descriptor : descriptors) {
            Objects.requireNonNull(descriptor, "module descriptor must not be null");
            if (modules.putIfAbsent(descriptor.id(), descriptor) != null) {
                throw new ModuleAssemblyException("duplicate module id: " + descriptor.id());
            }
        }
        return modules;
    }

    private static void verifyRequirements(Map<String, ModuleDescriptor> modules) {
        for (var descriptor : modules.values()) {
            for (var requirement : descriptor.requirements()) {
                var provider = modules.get(requirement.moduleId());
                if (provider == null) {
                    throw new ModuleAssemblyException(
                            "module %s has missing required module %s"
                                    .formatted(descriptor.id(), requirement.moduleId()));
                }
                if (provider.apiVersion().major() != requirement.requiredApiMajor()) {
                    throw new ModuleAssemblyException(
                            "module %s requires API major %d from %s but provider provides %s"
                                    .formatted(
                                            descriptor.id(),
                                            requirement.requiredApiMajor(),
                                            requirement.moduleId(),
                                            provider.apiVersion()));
                }
            }
        }
    }

    private static void visit(
            String moduleId,
            Map<String, ModuleDescriptor> modules,
            Map<String, VisitState> states,
            Deque<String> path,
            List<String> order) {
        var state = states.get(moduleId);
        if (state == VisitState.VISITED) {
            return;
        }
        if (state == VisitState.VISITING) {
            throw new ModuleAssemblyException("module dependency cycle detected: " + cyclePath(path, moduleId));
        }

        states.put(moduleId, VisitState.VISITING);
        path.addLast(moduleId);
        modules.get(moduleId).requirements().stream()
                .map(ModuleRequirement::moduleId)
                .sorted(Comparator.naturalOrder())
                .forEach(dependency -> visit(dependency, modules, states, path, order));
        path.removeLast();
        states.put(moduleId, VisitState.VISITED);
        order.add(moduleId);
    }

    private static String cyclePath(Deque<String> path, String repeatedModule) {
        var nodes = new ArrayList<String>();
        var include = false;
        for (var node : path) {
            if (node.equals(repeatedModule)) {
                include = true;
            }
            if (include) {
                nodes.add(node);
            }
        }
        nodes.add(repeatedModule);
        return String.join(" -> ", nodes);
    }

    private enum VisitState {
        VISITING,
        VISITED
    }
}

