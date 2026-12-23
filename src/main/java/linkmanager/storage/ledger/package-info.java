/**
 * Records durable save decisions and recovery generations in SQLite.
 * Reconciliation uses the recorded decision to distinguish rollback from deferred cleanup.
 */
package linkmanager.storage.ledger;
