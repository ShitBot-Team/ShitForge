package com.shitbot.shitforge.model;

import java.util.Locale;

public final class ItemRef {
    private final String provider;
    private final String id;
    private final String key;
    private final int hash;

    public ItemRef(String provider, String id) {
        this.provider = provider == null ? "" : provider.toLowerCase(Locale.ROOT);
        this.id = id == null ? "" : id;
        this.key = this.provider + ":" + this.id;
        this.hash = 31 * this.provider.hashCode() + this.id.hashCode();
    }

    public String getProvider() { return provider; }
    public String getId() { return id; }
    public String key() { return key; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ItemRef)) return false;
        ItemRef other = (ItemRef) o;
        return hash == other.hash && provider.equals(other.provider) && id.equals(other.id);
    }

    @Override
    public int hashCode() { return hash; }

    @Override
    public String toString() { return key; }
}
