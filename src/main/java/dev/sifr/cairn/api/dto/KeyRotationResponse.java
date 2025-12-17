package dev.sifr.cairn.api.dto;

public record KeyRotationResponse(KeyResponse replacement, KeyResponse retired) {
}
