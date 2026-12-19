package com.luma.books;

import com.luma.common.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "authors")
public class Author extends AuditedEntity {
    @Column(name = "name", nullable = false, length = 240)
    private String name;

    protected Author() {}

    public Author(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

}
