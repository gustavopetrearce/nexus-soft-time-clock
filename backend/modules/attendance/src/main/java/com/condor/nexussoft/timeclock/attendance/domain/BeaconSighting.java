package com.condor.nexussoft.timeclock.attendance.domain;

/**
 * Beacon Eddystone-UID que el celular vio al registrar (V42). Lo declara el cliente: es una señal
 * más, no una prueba por sí sola.
 */
public record BeaconSighting(String namespaceId, String instanceId, Integer rssi) {
}
