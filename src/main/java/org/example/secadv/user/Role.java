package org.example.secadv.user;

public enum Role {

    USER, ADMIN;

    public String key() {
        return "ROLE_" + name();
    }
}
