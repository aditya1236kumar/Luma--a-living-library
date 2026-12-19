package com.luma.auth;

import com.luma.common.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "roles")
public class Role extends AuditedEntity {
    @Column(name = "name", nullable = false, length = 40)
    private String name;

    protected Role() {}

    public Role(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

}
