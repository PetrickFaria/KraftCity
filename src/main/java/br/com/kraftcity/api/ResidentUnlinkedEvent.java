package br.com.kraftcity.api;

import java.util.UUID;
import net.minecraftforge.eventbus.api.bus.EventBus;
import net.minecraftforge.eventbus.api.event.MutableEvent;

/** Fired by the residential subsystem after an explicit link removal, including unloaded residents. */
public final class ResidentUnlinkedEvent extends MutableEvent {
    public static final EventBus<ResidentUnlinkedEvent> BUS = EventBus.create(ResidentUnlinkedEvent.class);
    public final UUID resident;
    public ResidentUnlinkedEvent(UUID resident) { this.resident=resident; }
}
