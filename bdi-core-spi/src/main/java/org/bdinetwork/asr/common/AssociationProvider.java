package org.bdinetwork.asr.common;

/// The identity of the association operating this register. The interface lets an application expose its association
/// identity through a CDI provider.
///
/// @implSpec Implementations are CDI beans. An application that injects this SPI must provide an association-specific
///           implementation; no generic default provider is shipped.
public interface AssociationProvider {

    /// Returns the association's registered legal name.
    String getLegalName();

    /// Returns the association's display name, as shown to users.
    String getFriendlyName();
}
