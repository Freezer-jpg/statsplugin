package de.deinname.statsplugin.core;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public final class ServiceRegistry {

    private final Map<Class<?>, Object> services = new LinkedHashMap<>();

    public <T> void register(Class<T> type, T service) {
        services.put(type, service);
    }

    public <T> Optional<T> find(Class<T> type) {
        Object service = services.get(type);
        if (service == null) return Optional.empty();
        return Optional.of(type.cast(service));
    }

    public <T> T require(Class<T> type) {
        return find(type).orElseThrow(() -> new IllegalStateException("Missing service: " + type.getName()));
    }

    public void clear() {
        services.clear();
    }
}
