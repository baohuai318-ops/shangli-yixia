package org.unione.app;

/** Tracks one greeting per visible home session, independent of rendering. */
final class ForegroundQuoteSession {
    private int index;
    private boolean needsQuote;
    ForegroundQuoteSession(){this(-1);}
    ForegroundQuoteSession(int retainedIndex){
        index=retainedIndex;
        needsQuote=retainedIndex<0;
    }
    int index(){return index;}
    boolean needsQuote(){return needsQuote;}
    void use(int next){index=next;needsQuote=false;}
    void onStop(boolean changingConfiguration,boolean internalScreen){
        if(!changingConfiguration&&!internalScreen)needsQuote=true;
    }
}
