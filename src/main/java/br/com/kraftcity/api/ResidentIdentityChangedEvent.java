package br.com.kraftcity.api;

import java.util.UUID;
import net.minecraftforge.eventbus.api.bus.EventBus;
import net.minecraftforge.eventbus.api.event.MutableEvent;

/** Successful, duplicate-guarded capture/release identity reconciliation. */
public final class ResidentIdentityChangedEvent extends MutableEvent {
    public static final EventBus<ResidentIdentityChangedEvent> BUS = EventBus.create(ResidentIdentityChangedEvent.class);
    public final UUID previous,current;
    public ResidentIdentityChangedEvent(UUID previous,UUID current){this.previous=previous;this.current=current;}
}
