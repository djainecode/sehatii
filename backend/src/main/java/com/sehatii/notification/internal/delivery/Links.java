package com.sehatii.notification.internal.delivery;

/** The frontend's address in a message's link, without a trailing slash ({@code sehatii.links.base-url}). */
final class Links {

    private Links() {
    }

    static String base(String baseUrl) {
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }
}
