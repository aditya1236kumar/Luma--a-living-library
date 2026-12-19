package com.luma.documents;

import java.io.IOException;
import java.util.UUID;

interface DocumentStorage {
    void put(UUID key, byte[] bytes) throws IOException;
    byte[] read(UUID key, int size) throws IOException;
    void delete(UUID key) throws IOException;
}
