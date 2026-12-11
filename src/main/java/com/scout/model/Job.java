package com.scout.model;

import java.net.URI;

public record Job(String id, String company, String title, String location, String description, URI url) {
}
