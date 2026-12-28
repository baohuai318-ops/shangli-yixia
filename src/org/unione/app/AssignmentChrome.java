package org.unione.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared native assignment visual language. Existing accessibility and dialog actions are retained. */
final class AssignmentChrome {
    private AssignmentChrome(){}
    private static int dp(Context c,int value){return Math.round(value*c.getResources().getDisplayMetrics().density);}
    private static GradientDrawable shape(Context c,int color,int radius,int border){
        GradientDrawable d=new GradientDrawable();d.setColor(c.getColor(color));d.setCornerRadius(dp(c,radius));
        if(border!=0)d.setStroke(dp(c,1),c.getColor(border));return d;
    }
    private static ColorStateList states(Context c,int normal,int disabled){
        return new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},
            new int[]{c.getColor(disabled),c.getColor(normal)});
    }
    static Button button(Context c){Button b=new Button(c);styleButton(b,false);return b;}
    static void styleButton(Button b,boolean primary){
        ButtonChrome.style(b,primary?ButtonChrome.Role.PRIMARY:ButtonChrome.Role.TINT);
    }
    static void option(CompoundButton b){
        Context c=b.getContext();b.setMinHeight(dp(c,48));b.setMinimumHeight(dp(c,48));b.setTextSize(15);
        b.setTextColor(c.getColor(R.color.ink));b.setPadding(dp(c,12),dp(c,8),dp(c,12),dp(c,8));
        b.setButtonTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},
            new int[]{c.getColor(R.color.accent),c.getColor(R.color.muted)}));
        StateListDrawable fill=new StateListDrawable();
        fill.addState(new int[]{android.R.attr.state_checked},shape(c,R.color.tint,15,R.color.accent));
        fill.addState(new int[]{},shape(c,R.color.paper,15,R.color.rule));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x14a8334d),fill,null));
        b.setCompoundDrawablePadding(dp(c,8));
    }
    static void editor(EditText e){
        Context c=e.getContext();e.setTextColor(c.getColor(R.color.ink));e.setHintTextColor(c.getColor(R.color.muted));
        e.setTextSize(16);e.setPadding(dp(c,13),dp(c,12),dp(c,13),dp(c,12));e.setMinHeight(dp(c,48));e.setBackgroundTintList(null);
        StateListDrawable fill=new StateListDrawable();
        fill.addState(new int[]{android.R.attr.state_focused},shape(c,R.color.surface,16,R.color.accent));
        fill.addState(new int[]{},shape(c,R.color.paper,16,R.color.rule));
        e.setBackground(fill);
    }
    static void card(LinearLayout card){
        Context c=card.getContext();card.setPadding(dp(c,16),dp(c,12),dp(c,16),dp(c,16));
        card.setBackground(shape(c,R.color.surface,24,0));
    }

    enum Icon {BACK,IMAGE,FILE,CAMERA,TRASH,REMOVE,COPY,NEXT}
    static Button icon(Context c,Icon icon,String description,Runnable action){
        Button b=new Button(c){
            final android.graphics.Paint pen=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas canvas){
                super.onDraw(canvas);
                float scale=getResources().getDisplayMetrics().density;
                canvas.save();canvas.translate(getWidth()/2f-12*scale,getHeight()/2f-12*scale);canvas.scale(scale,scale);
                drawIcon(canvas,pen,icon,c.getColor(isEnabled()?((icon==Icon.TRASH||icon==Icon.BACK)?R.color.accent:R.color.muted):R.color.rule));canvas.restore();
            }
        };
        b.setText("");b.setContentDescription(description);b.setTooltipText(description);
        b.setMinWidth(0);b.setMinimumWidth(dp(c,48));b.setMinHeight(0);b.setMinimumHeight(dp(c,48));b.setPadding(0,0,0,0);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x18a8334d),null,shape(c,R.color.surface,24,0)));
        b.setStateListAnimator(null);b.setElevation(0);b.setOnClickListener(v->action.run());return b;
    }
    static void back(LinearLayout parent,Runnable action){
        Context c=parent.getContext();parent.addView(icon(c,Icon.BACK,"返回",action),dp(c,48),dp(c,48));
    }
    private static void drawIcon(android.graphics.Canvas c,android.graphics.Paint p,Icon icon,int color){
        p.setStyle(android.graphics.Paint.Style.STROKE);p.setColor(color);p.setStrokeWidth(1.8f);
        p.setStrokeCap(android.graphics.Paint.Cap.ROUND);p.setStrokeJoin(android.graphics.Paint.Join.ROUND);
        android.graphics.Path path=new android.graphics.Path();
        switch(icon){
            case BACK -> {path.moveTo(14.5f,5);path.lineTo(7,12);path.lineTo(14.5f,19);c.drawPath(path,p);}
            case NEXT -> {path.moveTo(9,6);path.lineTo(15,12);path.lineTo(9,18);c.drawPath(path,p);}
            case IMAGE -> {c.drawRoundRect(3,4,21,20,3,3,p);c.drawCircle(8.5f,9,1.6f,p);path.moveTo(4,17);path.lineTo(10,12);path.lineTo(14,16);path.lineTo(17,13);path.lineTo(20,16);c.drawPath(path,p);}
            case FILE -> {path.moveTo(6,3);path.lineTo(14,3);path.lineTo(19,8);path.lineTo(19,20);path.lineTo(6,20);path.close();c.drawPath(path,p);c.drawLine(14,3,14,8,p);c.drawLine(14,8,19,8,p);c.drawLine(9,12,16,12,p);c.drawLine(9,16,16,16,p);}
            case CAMERA -> {c.drawRoundRect(3,7,21,20,3,3,p);path.moveTo(8,7);path.lineTo(9.5f,4);path.lineTo(14.5f,4);path.lineTo(16,7);c.drawPath(path,p);c.drawCircle(12,13.5f,3.2f,p);}
            case TRASH -> {c.drawLine(4,7,20,7,p);path.moveTo(9,7);path.lineTo(9,4);path.lineTo(15,4);path.lineTo(15,7);c.drawPath(path,p);path.reset();path.moveTo(6,7);path.lineTo(7.4f,20);path.lineTo(16.6f,20);path.lineTo(18,7);c.drawPath(path,p);c.drawLine(10,10,10.5f,17,p);c.drawLine(14,10,13.5f,17,p);}
            case REMOVE -> {c.drawLine(7,7,17,17,p);c.drawLine(17,7,7,17,p);}
            case COPY -> {c.drawRoundRect(8,7,20,20,2,2,p);path.moveTo(5,16);path.lineTo(4,16);path.lineTo(4,4);path.lineTo(15,4);c.drawPath(path,p);}
        }
    }
    private static View glyph(Context c,Icon icon){
        View v=new View(c){
            final android.graphics.Paint pen=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas canvas){
                float scale=getResources().getDisplayMetrics().density*.82f;canvas.save();
                canvas.translate(getWidth()/2f-12*scale,getHeight()/2f-12*scale);canvas.scale(scale,scale);
                drawIcon(canvas,pen,icon,c.getColor(R.color.muted));canvas.restore();
            }
        };v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return v;
    }
    static LinearLayout fileRow(Context c,String name,Runnable open,Runnable remove){
        LinearLayout row=new LinearLayout(c);row.setGravity(android.view.Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(c,48));
        row.addView(glyph(c,Icon.FILE),dp(c,32),dp(c,40));
        TextView label=new TextView(c);Chrome.type(label,14);label.setTextColor(c.getColor(R.color.ink));label.setText(name);
        label.setMaxLines(2);label.setEllipsize(android.text.TextUtils.TruncateAt.END);label.setPadding(dp(c,3),dp(c,5),dp(c,3),dp(c,5));
        row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        if(remove!=null)row.addView(icon(c,Icon.REMOVE,"移除 "+name,remove),dp(c,48),dp(c,48));
        if(open!=null){
            row.addView(glyph(c,Icon.NEXT),dp(c,28),dp(c,40));
            row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x18a8334d),shape(c,R.color.paper,12,0),null));
            row.setContentDescription(name);row.setFocusable(true);row.setOnClickListener(v->open.run());
        }
        return row;
    }
    /** Preserve the actual platform DialogInterface callbacks and choice semantics. */
    static final class Dialog extends AlertDialog.Builder {
        Dialog(Context c){super(c);}
        @Override public AlertDialog show(){
            AlertDialog dialog=super.show();Context c=getContext();Window w=dialog.getWindow();
            if(w!=null){
                w.setBackgroundDrawable(shape(c,R.color.surface,28,0));
                int width=Math.min(dp(c,420),c.getResources().getDisplayMetrics().widthPixels-dp(c,40));
                w.setLayout(Math.max(dp(c,220),width),android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
                w.getDecorView().setClipToOutline(true);
            }
            Button positive=dialog.getButton(AlertDialog.BUTTON_POSITIVE);if(positive!=null)styleButton(positive,true);
            Button negative=dialog.getButton(AlertDialog.BUTTON_NEGATIVE);if(negative!=null)styleButton(negative,false);
            Button neutral=dialog.getButton(AlertDialog.BUTTON_NEUTRAL);if(neutral!=null)styleButton(neutral,false);
            TextView message=dialog.findViewById(android.R.id.message);if(message!=null){message.setTextColor(c.getColor(R.color.ink));message.setTextSize(16);}
            return dialog;
        }
    }
}
