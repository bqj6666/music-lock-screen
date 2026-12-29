package com.os4.musiccover.pixel;

import android.graphics.Rect;
import android.media.session.MediaSession;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import java.util.ArrayList;
import com.os4.musiccover.Xp;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;

/** Android 17 SceneContainer. All Compose types here belong to SystemUI's loader. */
final class SceneMedia {
    private static final String UI="com.android.systemui.media.remedia.ui.";
    private static final String LAYOUT="androidx.compose.ui.layout.";
    final Method visibility;
    final List<SceneRoute.Carousel> carousels;
    final List<SceneRoute> routes=new ArrayList<>(2);
    private int visibilityCalls, locationCalls, lockCalls, carouselCalls, boundCalls;
    int installedRoutes;
    Runnable requestFrame;
    private final Method positioned, attached, bounds, cards, index;
    private final Field behavior, left, top, right, bottom;
    private final CardAccess cardAccess;
    private final Class<?> function;
    private final Object unit;
    private final ArrayList<Slot> slots=new ArrayList<>(4);
    private boolean warned;
    private SceneLayer layer;
    private Slot currentSlot;
    private boolean controlling;
    String label="", pkg="", reason="no-lock-media";
    int count, current;
    MediaSession.Token selected;
    Bitmap art;

    /** Resolves fields/getters against public Remedia interfaces instead of $cards$2$1$1. */
    static final class CardAccess {
        private final Class<?> sessionModel, dataModel, loadedIcon;
        private final Method cardTitleGetter, cardBackgroundGetter, sessionPackageGetter;
        private final Field tokenField, packageField, backgroundField, drawableField;
        private final Method tokenGetter, drawableGetter;
        private final java.util.WeakHashMap<Class<?>, PageFields> pageCache=new java.util.WeakHashMap<>();
        private final java.util.WeakHashMap<Class<?>, Field> dataFieldCache=new java.util.WeakHashMap<>();

        private static final class PageFields {
            final Field titleField, markedField, sessionField;
            final boolean sessionResolved;
            PageFields(Field titleField, Field markedField, Field sessionField, boolean sessionResolved) {
                this.titleField=titleField;
                this.markedField=markedField;
                this.sessionField=sessionField;
                this.sessionResolved=sessionResolved;
            }
        }

        CardAccess(Class<?> cardModel, Class<?> sessionModel, Class<?> dataModel, Class<?> loadedIcon)
                throws NoSuchFieldException {
            this.sessionModel=sessionModel;
            this.dataModel=dataModel;
            this.loadedIcon=loadedIcon;
            this.cardTitleGetter=PixelReflect.optionalMethod(cardModel,"getTitle");
            this.cardBackgroundGetter=PixelReflect.optionalMethod(cardModel,"getBackground");
            this.sessionPackageGetter=PixelReflect.optionalMethod(sessionModel,"getPackageName");
            this.tokenField=PixelReflect.optionalField(dataModel,"token");
            this.tokenGetter=PixelReflect.optionalMethod(dataModel,"getToken");
            if (tokenField==null && tokenGetter==null) throw new NoSuchFieldException("token");
            this.packageField=PixelReflect.optionalField(dataModel,"packageName");
            this.backgroundField=PixelReflect.optionalField(dataModel,"background");
            this.drawableField=loadedIcon==null ? null : PixelReflect.optionalField(loadedIcon,"drawable");
            this.drawableGetter=loadedIcon==null ? null : PixelReflect.optionalMethod(loadedIcon,"getDrawable");
        }

        private static Field findUniqueFieldByType(Class<?> owner, Class<?> expected) {
            Field match=null;
            for (Class<?> c=owner; c!=null && c!=Object.class; c=c.getSuperclass()) {
                for (Field f:c.getDeclaredFields()) {
                    if (f.isSynthetic() && f.getType()==Object.class) continue;
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    if (expected.isAssignableFrom(f.getType())) {
                        if (match!=null) return null;
                        f.setAccessible(true);
                        match=f;
                    }
                }
            }
            return match;
        }

        private static Field findUniqueFieldByValue(Object instance, Class<?> expected) {
            Field match=null;
            for (Class<?> c=instance.getClass(); c!=null && c!=Object.class; c=c.getSuperclass()) {
                for (Field f:c.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    if (f.getType().isPrimitive()) continue;
                    try {
                        f.setAccessible(true);
                        Object value=f.get(instance);
                        if (expected.isInstance(value)) {
                            if (match!=null) return null;
                            match=f;
                        }
                    } catch (IllegalAccessException ignored) {}
                }
            }
            return match;
        }

        private synchronized PageFields pageFields(Object page) {
            Class<?> cls=page.getClass();
            PageFields cached=pageCache.get(cls);
            if (cached!=null && cached.sessionResolved) return cached;
            Field titleField=cached!=null ? cached.titleField : PixelReflect.optionalField(cls,"title");
            if (titleField!=null && !String.class.isAssignableFrom(titleField.getType())) titleField=null;
            Field markedField=cached!=null ? cached.markedField : PixelReflect.optionalField(cls,"$isCurrentSession");
            if (markedField!=null && markedField.getType()!=boolean.class) markedField=null;
            Field sessionField=PixelReflect.optionalField(cls,"$session");
            if (sessionField==null) sessionField=findUniqueFieldByType(cls,sessionModel);
            if (sessionField==null) sessionField=findUniqueFieldByValue(page,sessionModel);
            boolean resolved=sessionField!=null;
            PageFields result=new PageFields(titleField,markedField,sessionField,resolved);
            pageCache.put(cls,result);
            return result;
        }

        private synchronized Field dataField(Object session) {
            Class<?> cls=session.getClass();
            if (dataFieldCache.containsKey(cls)) {
                Field cached=dataFieldCache.get(cls);
                if (cached!=null) return cached;
            }
            Field f=PixelReflect.optionalField(cls,"$dataModel");
            if (f==null) f=findUniqueFieldByType(cls,dataModel);
            if (f==null) f=findUniqueFieldByValue(session,dataModel);
            if (f!=null) dataFieldCache.put(cls,f);
            return f;
        }

        boolean isMarked(Object page) throws IllegalAccessException {
            if (page==null) return false;
            Field f=pageFields(page).markedField;
            return f!=null && f.getBoolean(page);
        }

        boolean hasSession(Object page) {
            return page!=null && pageFields(page).sessionField!=null;
        }

        String readTitle(Object page) throws ReflectiveOperationException {
            Field f=pageFields(page).titleField;
            if (f!=null && f.get(page) instanceof String s) return s;
            if (cardTitleGetter!=null && cardTitleGetter.getDeclaringClass().isInstance(page)) {
                Object val=cardTitleGetter.invoke(page);
                if (val instanceof String s) return s;
            }
            return "";
        }

        Object readSession(Object page) throws IllegalAccessException {
            Field f=pageFields(page).sessionField;
            return f==null ? null : f.get(page);
        }

        Object readDataModel(Object session) throws IllegalAccessException {
            if (session==null) return null;
            Field f=dataField(session);
            return f==null ? null : f.get(session);
        }

        MediaSession.Token readToken(Object source) throws ReflectiveOperationException {
            if (source==null) return null;
            Object val=tokenField!=null ? tokenField.get(source) : tokenGetter.invoke(source);
            return val instanceof MediaSession.Token t ? t : null;
        }

        String readPackage(Object source, Object session) throws ReflectiveOperationException {
            if (source!=null && packageField!=null) {
                Object val=packageField.get(source);
                if (val instanceof String s && !s.isEmpty()) return s;
            }
            if (session!=null && sessionPackageGetter!=null
                    && sessionPackageGetter.getDeclaringClass().isInstance(session)) {
                Object val=sessionPackageGetter.invoke(session);
                if (val instanceof String s) return s;
            }
            return "";
        }

        Bitmap readArtwork(Object source, Object page) {
            Bitmap b=null;
            if (source!=null && backgroundField!=null) {
                try { b=artworkIcon(backgroundField.get(source)); }
                catch (IllegalAccessException ignored) {}
            }
            if (b==null && page!=null && cardBackgroundGetter!=null
                    && cardBackgroundGetter.getDeclaringClass().isInstance(page)) {
                try { b=artworkIcon(cardBackgroundGetter.invoke(page)); }
                catch (ReflectiveOperationException ignored) {}
            }
            return b;
        }

        private Bitmap artworkIcon(Object icon) {
            if (icon==null || loadedIcon==null || !loadedIcon.isInstance(icon)) return null;
            try {
                Object d=drawableField!=null ? drawableField.get(icon)
                        : drawableGetter!=null ? drawableGetter.invoke(icon) : null;
                if (d instanceof BitmapDrawable bd) {
                    Bitmap b=bd.getBitmap();
                    if (b!=null && !b.isRecycled() && b.getWidth()<=4096 && b.getHeight()<=4096) return b;
                }
            } catch (ReflectiveOperationException ignored) {}
            return null;
        }
    }

    SceneMedia(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> keyguard=loader.loadClass("com.android.systemui.keyguard.ui.viewmodel.KeyguardMediaViewModel");
        visibility=PixelReflect.method(keyguard,"isMediaVisible");
        behavior=PixelReflect.field(keyguard,"mediaUiBehavior");
        Class<?> vm=loader.loadClass(UI+"viewmodel.MediaViewModel");
        cards=PixelReflect.method(vm,"getCards");
        index=PixelReflect.method(vm,"getCurrentIndex");
        Class<?> cardModel=loader.loadClass(UI+"viewmodel.MediaCardViewModel");
        Class<?> sessionModel=loader.loadClass("com.android.systemui.media.remedia.domain.model.MediaSessionModel");
        Class<?> dataModel=loader.loadClass("com.android.systemui.media.remedia.data.model.MediaDataModel");
        Class<?> loadedIcon=null;
        try {
            loadedIcon=loader.loadClass("com.android.systemui.common.shared.model.Icon$Loaded");
        } catch (ClassNotFoundException ignored) {}
        cardAccess=new CardAccess(cardModel,sessionModel,dataModel,loadedIcon);

        Class<?> modifier=loader.loadClass("androidx.compose.ui.Modifier");
        Class<?> composer=loader.loadClass("androidx.compose.runtime.Composer");
        Class<?> location=null;
        try { location=loader.loadClass(UI+"compose.Media$Location"); }
        catch (ClassNotFoundException ignored) {} // Older builds can still publish visibility.
        Class<?> mediaKt=loader.loadClass(UI+"compose.MediaKt");
        for (Method m:mediaKt.getDeclaredMethods()) {
            if (location!=null && m.getName().equals("Media")) {
                SceneRoute route=SceneRoute.resolve(m,behavior.getType(),location);
                if (route!=null) routes.add(route);
            }
        }
        carousels=SceneRoute.Carousel.resolveCarousels(mediaKt,vm,behavior.getType(),modifier,composer);
        if (carousels.isEmpty()) throw new NoSuchMethodException("CardCarousel");
        Class<?> coords=loader.loadClass(LAYOUT+"LayoutCoordinates");
        attached=PixelReflect.methodStartingWith(coords,"isAttached",boolean.class);
        bounds=PixelReflect.method(loader.loadClass(LAYOUT+"LayoutCoordinatesKt"),"boundsInWindow",coords,boolean.class);
        Class<?> rect=bounds.getReturnType();
        left=PixelReflect.field(rect,"left"); top=PixelReflect.field(rect,"top");
        right=PixelReflect.field(rect,"right"); bottom=PixelReflect.field(rect,"bottom");
        function=loader.loadClass("kotlin.jvm.functions.Function1");
        positioned=PixelReflect.method(loader.loadClass(LAYOUT+"OnGloballyPositionedModifierKt"),
                "onGloballyPositioned",modifier,function);
        unit=PixelReflect.field(loader.loadClass("kotlin.Unit"),"INSTANCE").get(null);
        try { layer=new SceneLayer(loader,modifier,function,unit); }
        catch (Throwable unavailable) { Xp.w("[HMC-Pixel] Native media layer unavailable"); }
    }

    // Recomposition can leave an outgoing keyguard and a new one alive together.
    // Never let a late visibility/position callback overwrite another card's binding.
    private final class Slot {
        final WeakReference<Object> lockBehavior;
        final Object callback;
        SceneLayer.Binding binding;
        void reset() { if (binding!=null) binding.reset(); }
        WeakReference<Object> model=new WeakReference<>(null);
        WeakReference<Object> coordinates=new WeakReference<>(null);
        WeakReference<Object> original=new WeakReference<>(null), observed=new WeakReference<>(null);
        WeakReference<Object> owner=new WeakReference<>(null);
        boolean visible, otherSurface, located;
        long nextVisibilityCheck;
        void show(boolean value) {
            if (visible==value) return;
            visible=value;
            if (requestFrame!=null) requestFrame.run();
        }

        Slot(Object behavior) {
            lockBehavior=new WeakReference<>(behavior);
            callback=Proxy.newProxyInstance(function.getClassLoader(),new Class<?>[]{function},(proxy,method,args) -> {
                switch (method.getName()) {
                    case "hashCode": return System.identityHashCode(proxy);
                    case "equals": return proxy==args[0];
                    case "toString": return "LockscreenMediaPosition";
                    case "invoke":
                        if (coordinates.get()!=args[0]) {
                            coordinates=new WeakReference<>(args[0]);
                            if (requestFrame!=null) requestFrame.run();
                        }
                        return unit;
                    default: return null;
                }
            });
        }

        Object[] observe(SceneRoute.Carousel route,List<?> args) throws ReflectiveOperationException {
            Object source=args.get(route.modifierIndex);
            if (source==null) return null;
            Object vmArg=args.get(route.vmIndex);
            if (model.get()!=vmArg) model=new WeakReference<>(vmArg);
            Object result=observed.get();
            if (source==result) return null;
            // A restart lambda can pass our existing modifier back to the hook.
            if (source!=original.get() || result==null) {
                Object base=source;
                if (layer!=null && located && !otherSurface) {
                    try {
                        if (binding==null) {
                            binding=layer.new Binding();
                            // Start a new lock-only composition hidden until it has a position.
                            if (controlling) binding.fade(0);
                        }
                        if (!binding.failed) base=binding.wrap(source);
                    } catch (Throwable failure) { reset(); binding=null; warn(failure); }
                }
                result=positioned.invoke(null,base,callback);
                original=new WeakReference<>(source);
                observed=new WeakReference<>(result);
            }
            Object[] copy=args.toArray();
            copy[route.modifierIndex]=result;
            return copy;
        }
    }

    private Slot find(Object key) {
        for (int i=slots.size()-1;i>=0;i--) {
            Slot slot=slots.get(i);
            if (key==slot.lockBehavior.get()) return slot;
        }
        return null;
    }

    private Slot register(Object key) {
        Slot slot=find(key);
        if (slot==null) {
            slot=new Slot(key);
            if (slots.size()==4) slots.remove(0).reset();
            slots.add(slot);
        }
        return slot;
    }

    void visibility(Object owner,boolean show) {
        try {
            visibilityCalls++;
            Object key=behavior.get(owner);
            if (key==null) return;
            Slot slot=register(key);
            if (slot.owner.get()!=owner) slot.owner=new WeakReference<>(owner);
            slot.show(show && !slot.otherSurface);
        } catch (Throwable t) { warn(t); }
    }

    // Establish identity before Media() calls CardCarousel(), including when ART
    // inlined the visibility getter or only the inner composable restarted.
    void placement(SceneRoute route,List<?> args) {
        try {
            locationCalls++;
            Object key=args.get(route.behaviorIndex);
            if (key==null) return;
            if (!route.lockscreen(args)) {
                Slot old=find(key);
                if (old!=null) {
                    old.reset();
                    old.otherSurface=true;
                    old.show(false);
                    old.coordinates.clear();
                    old.model.clear();
                }
                return;
            }
            lockCalls++;
            Slot slot=register(key);
            slot.otherSurface=false;
            slot.located=true;
            if (controlling && slot!=currentSlot && slot.binding!=null) slot.binding.fade(0);
            Object owner=slot.owner.get();
            // Honor a real hidden state. A cached false can predate the new composition.
            if (!slot.visible) slot.show(owner==null || Boolean.TRUE.equals(visibility.invoke(owner)));
        } catch (Throwable t) { warn(t); }
    }

    Object[] observe(SceneRoute.Carousel route,List<?> args) {
        try {
            carouselCalls++;
            Object key=args.get(route.behaviorIndex);
            Slot slot=key==null ? null : find(key);
            if (slot==null || slot.otherSurface) return null;
            boundCalls++;
            return slot.observe(route,args);
        } catch (Throwable t) { warn(t); return null; }
    }

    // Only read retained state. read() and visibility() can request a new frame.
    String sampleBindings() {
        StringBuilder result=new StringBuilder();
        try {
            for (Slot slot:slots) {
                if (result.length()>0) result.append(',');
                result.append(slot.otherSurface ? "other" : slot.located ? "lock" : "unknown");
                if (slot.visible) result.append("+visible");
                if (slot.owner.get()!=null) result.append("+owner");
                if (slot.model.get()!=null) result.append("+model");
                Object node=slot.coordinates.get();
                if (node!=null) result.append(Boolean.TRUE.equals(attached.invoke(node)) ? "+attached" : "+detached");
            }
            return result.length()==0 ? "none" : result.toString();
        } catch (Throwable t) { return "unavailable"; }
    }

    private SceneLayer.Binding binding() {
        return currentSlot!=null && currentSlot.located && !currentSlot.otherSurface ? currentSlot.binding : null;
    }

    boolean lockModel(Object model) {
        if (model==null) return false;
        for (Slot slot:slots)
            if (slot.located && !slot.otherSurface && slot.model.get()==model) return true;
        return false;
    }

    boolean canMove() {
        SceneLayer.Binding b=binding();
        return b!=null && b.ready && !b.failed;
    }

    int applied() {
        SceneLayer.Binding b=binding();
        return b==null ? 0 : b.applied;
    }

    void move(int dy,Rect card,Rect sensor,int radius) {
        SceneLayer.Binding b=binding();
        if (b==null) return;
        b.move(dy,card.width(),card.height(),sensor.centerX()-card.left,sensor.centerY()-card.top-dy,radius);
    }

    boolean awaitingLayer() {
        SceneLayer.Binding b=binding();
        return b!=null && !b.failed && !b.ready;
    }

    // There may be two attached lockscreen carousels during a Scene change.
    // Never modify the QS route, even when SystemUI reuses a behavior object.
    void fade(float fraction) {
        SceneLayer.Binding b=binding();
        controlling=true;
        for (int i=0;i<slots.size();i++) {
            Slot slot=slots.get(i);
            if (slot.located && !slot.otherSurface && slot.binding!=null && slot.binding!=b)
                slot.binding.fade(0);
        }
        if (b!=null) b.fade(Math.round(255*Math.max(0f,Math.min(1f,fraction))));
    }

    void resetPosition() {
        controlling=false;
        for (int i=0;i<slots.size();i++) slots.get(i).reset();
    }

    private Rect measured(Object node,boolean clipped) throws ReflectiveOperationException {
        Object r=bounds.invoke(null,node,clipped);
        Rect rect=new Rect();
        rect.set(Math.round(left.getFloat(r)),Math.round(top.getFloat(r)),
                Math.round(right.getFloat(r)),Math.round(bottom.getFloat(r)));
        return rect;
    }

    // A one-shot geometry check after motion settles. Never call readCard here:
    // it owns session selection and the unshifted layout anchor.
    String geometry(Rect original,int target) {
        try {
            Object node=currentSlot==null ? null : currentSlot.coordinates.get();
            if (node==null || !Boolean.TRUE.equals(attached.invoke(node))) return "card-detached";
            Rect actual=measured(node,false), clipped=measured(node,true);
            String check=target>0 && target==applied() && actual.top>=target && clipped.isEmpty()
                    ? "parked" : SceneLayout.check(target,applied(),original.top,actual.top,
                    actual.height(),clipped.height());
            return check+" target="+target+" shift="+applied()+" base="+original.toShortString()
                    +" actual="+actual.toShortString()+" clip="+clipped.toShortString();
        } catch (Throwable failure) { return "card-unavailable"; }
    }

    String diagnostics() {
        return "routes="+installedRoutes+" visibleCalls="+visibilityCalls+" media="+locationCalls
                +" lock="+lockCalls+" carousel="+carouselCalls+" matched="+boundCalls
                +" layer="+(layer==null ? "absent" : canMove() ? "ready" :
                binding()!=null && binding().failed ? "failed" : "idle")+" shift="+applied();
    }

    private int page(List<?> pages,int i) throws IllegalAccessException {
        int active=-1;
        if ((i<0 || i>=pages.size()) && pages.size()>1) {
            for (int n=0;n<pages.size();n++) {
                Object item=pages.get(n);
                if (!cardAccess.isMarked(item)) continue;
                if (active!=-1) return -1;
                active=n;
            }
        }
        return SceneSelection.page(i,pages.size(),active);
    }

    boolean read(Rect out) {
        reason=slots.isEmpty() ? "no-lock-media" : "media-hidden";
        count=0; current=-1;
        for (int i=slots.size()-1;i>=0;i--) {
            Slot slot=slots.get(i);
            if (slot.otherSurface) continue;
            Object node=slot.coordinates.get(), vm=slot.model.get();
            // A retained composition may wake without another Media() call.
            if (!slot.visible && slot.located && node!=null && vm!=null) {
                Object owner=slot.owner.get();
                long now=System.nanoTime();
                if (owner!=null && now>=slot.nextVisibilityCheck) {
                    slot.nextVisibilityCheck=now+250_000_000L;
                    try {
                        if (Boolean.TRUE.equals(attached.invoke(node)))
                            slot.show(Boolean.TRUE.equals(visibility.invoke(owner)));
                    } catch (Throwable t) { warn(t); }
                }
            }
            if (!slot.visible) continue;
            if (vm==null) { reason="no-carousel"; continue; }
            if (node==null) { reason="no-layout"; continue; }
            try {
                if (!Boolean.TRUE.equals(attached.invoke(node))) { reason="detached"; continue; }
                if (currentSlot!=slot) {
                    if (currentSlot!=null && currentSlot.located && !currentSlot.otherSurface
                            && currentSlot.binding!=null && controlling) currentSlot.binding.fade(0);
                    currentSlot=slot;
                }
                return readCard(out,node,vm);
            } catch (Throwable t) { reason="read-failed"; warn(t); }
        }
        return false;
    }

    private boolean readCard(Rect out,Object node,Object vm) throws ReflectiveOperationException {
        reason="no-bounds";
        // Measure the untranslated card, even while the layer is animating.
        int moved=applied();
        // During wake only a slice of the card may be inside its parent clip.
        // Use the measured height, but require some visibility for a new binding.
        if (moved==0 && measured(node,true).isEmpty()) return false;
        Object r=bounds.invoke(null,node,false);
        out.set(Math.round(left.getFloat(r)),Math.round(top.getFloat(r)),
                Math.round(right.getFloat(r)),Math.round(bottom.getFloat(r)));
        if (out.isEmpty()) return false;
        SceneLayer.Binding active=binding();
        if (active!=null) {
            out.offset(0,active.anchor.read(out.top,moved)-out.top);
        }
        List<?> pages=(List<?>)cards.invoke(vm);
        reason="no-page";
        count=pages.size();
        current=page(pages,(Integer)index.invoke(vm));
        if (current<0) return false;
        Object page=pages.get(current);
        if (page==null || !cardAccess.hasSession(page)) return false;
        String text=cardAccess.readTitle(page);
        Object item=cardAccess.readSession(page);
        Object source=cardAccess.readDataModel(item);
        selected=cardAccess.readToken(source);
        pkg=cardAccess.readPackage(source,item);
        label=text==null ? "" : text;
        art=cardAccess.readArtwork(source,page);
        reason="no-identity";
        return selected!=null || !label.isEmpty();
    }

    private void warn(Throwable t) {
        if (!warned) Xp.w("[HMC-Pixel] Scene read "+t.getClass().getSimpleName());
        warned=true;
    }
}
