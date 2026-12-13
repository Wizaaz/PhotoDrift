package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;

import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.List;
import java.util.function.Consumer;

final class AlbumDialog {
    static void show(Activity activity,List<Photo> photos,String selectedId,Consumer<AlbumGroups.Album> selected){
        List<AlbumGroups.Album> albums=AlbumGroups.from(photos);Dialog dialog=PhotoSheet.create(activity);
        java.util.function.IntUnaryOperator dp=n->Math.round(n*activity.getResources().getDisplayMetrics().density);
        LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp.applyAsInt(20),dp.applyAsInt(24),dp.applyAsInt(20),dp.applyAsInt(12));
        TextView title=new TextView(activity);title.setText("按相册整理");title.setTextSize(22);title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);title.setTextColor(activity.getColor(R.color.ink));title.setPadding(dp.applyAsInt(12),0,0,dp.applyAsInt(16));panel.addView(title);
        ListView list=new ListView(activity);list.setBackground(new ContinuousCornerDrawable(activity.getColor(R.color.sheet_group),dp.applyAsInt(ContinuousCorner.CARD)));list.setClipToOutline(true);list.setPadding(dp.applyAsInt(8),dp.applyAsInt(8),dp.applyAsInt(8),dp.applyAsInt(8));list.setSelector(android.R.color.transparent);list.setDivider(null);list.setVerticalScrollBarEnabled(false);panel.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        list.setAdapter(new BaseAdapter(){
            @Override public int getCount(){return albums.size()+1;}
            @Override public Object getItem(int position){return position==0?null:albums.get(position-1);}
            @Override public long getItemId(int position){return position;}
            @Override public View getView(int position,View recycled,ViewGroup parent){
                TextView row=recycled instanceof TextView?(TextView)recycled:new TextView(activity);
                AlbumGroups.Album album=position==0?null:albums.get(position-1);boolean checked=album==null?selectedId==null:album.id.equals(selectedId);
                row.setText(album==null?"全部相册":album.name+"  ·  "+album.ids.size()+" 张");row.setTextSize(16);row.setTextColor(activity.getColor(R.color.ink));
                row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp.applyAsInt(12),dp.applyAsInt(16),dp.applyAsInt(12),dp.applyAsInt(16));row.setMinHeight(dp.applyAsInt(56));row.setSingleLine(false);
                row.setContentDescription(album==null?"全部相册":album.name+"，"+album.ids.size()+" 张");row.setSelected(checked);row.setStateDescription(checked?"当前相册":null);
                android.graphics.drawable.Drawable icon=activity.getDrawable(checked?R.drawable.ic_check:R.drawable.ic_album).mutate();icon.setTint(AppAppearance.accent(activity));icon.setBounds(0,0,dp.applyAsInt(22),dp.applyAsInt(22));row.setCompoundDrawablePadding(dp.applyAsInt(16));row.setCompoundDrawablesRelative(icon,null,null,null);
                ContinuousCornerDrawable mask=new ContinuousCornerDrawable(Color.WHITE,dp.applyAsInt(ContinuousCorner.LARGE));
                row.setBackground(new RippleDrawable(ColorStateList.valueOf((AppAppearance.accent(activity)&0xFFFFFF)|0x18000000),null,mask));return row;
            }
        });
        list.setOnItemClickListener((parent,view,position,id)->{dialog.dismiss();selected.accept(position==0?null:albums.get(position-1));});
        int count=Math.min(7,albums.size()+1);int height=dp.applyAsInt(108)+(int)(dp.applyAsInt(56)*Math.max(1,activity.getResources().getConfiguration().fontScale)*count);
        PhotoSheet.show(activity,dialog,panel,height);
    }
}
