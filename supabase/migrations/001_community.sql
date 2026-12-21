-- SwayInk Studio Community Schema + Storage + RLS
-- Safe for school/classroom environments: all uploads and comments pass through
-- server-side Edge Functions with Turkish/English text filtering + Gemini Vision moderation.

create extension if not exists pgcrypto;

-- 1. Profiles
create table if not exists public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    display_name text not null check (char_length(display_name) between 1 and 32),
    is_anonymous boolean not null default true,
    created_at timestamptz not null default now()
);

-- 2. Community Posts
create table if not exists public.community_posts (
    id uuid primary key default gen_random_uuid(),
    author_id uuid references auth.users(id) on delete set null,
    author_name text not null check (char_length(author_name) between 1 and 32),
    title text not null check (char_length(title) between 1 and 80),
    description text not null default '' check (char_length(description) <= 400),
    media_type text not null check (media_type in ('png', 'gif')),
    media_url text not null,
    project_json_url text,
    width int not null check (width between 64 and 4096),
    height int not null check (height between 64 and 4096),
    likes_count int not null default 0,
    comments_count int not null default 0,
    reports_count int not null default 0,
    status text not null default 'published' check (status in ('published', 'quarantined', 'rejected')),
    moderation_reason text,
    created_at timestamptz not null default now()
);

create index if not exists idx_community_posts_status_created
    on public.community_posts (status, created_at desc);
create index if not exists idx_community_posts_status_likes
    on public.community_posts (status, likes_count desc, created_at desc);
create index if not exists idx_community_posts_author_created
    on public.community_posts (author_id, created_at desc);

-- 3. Likes
create table if not exists public.community_likes (
    post_id uuid not null references public.community_posts(id) on delete cascade,
    user_id uuid not null references auth.users(id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (post_id, user_id)
);

-- 4. Comments
create table if not exists public.community_comments (
    id uuid primary key default gen_random_uuid(),
    post_id uuid not null references public.community_posts(id) on delete cascade,
    author_id uuid references auth.users(id) on delete set null,
    author_name text not null check (char_length(author_name) between 1 and 32),
    body text not null check (char_length(body) between 1 and 400),
    status text not null default 'published' check (status in ('published', 'hidden')),
    created_at timestamptz not null default now()
);

create index if not exists idx_community_comments_post_created
    on public.community_comments (post_id, status, created_at asc);
create index if not exists idx_community_comments_author_created
    on public.community_comments (author_id, created_at desc);

-- 5. Reports (auto-quarantine after 3 distinct reports)
create table if not exists public.community_reports (
    post_id uuid not null references public.community_posts(id) on delete cascade,
    reporter_id uuid not null references auth.users(id) on delete cascade,
    reason text not null check (char_length(reason) between 1 and 200),
    created_at timestamptz not null default now(),
    primary key (post_id, reporter_id)
);

-- 6. Triggers to maintain counters & auto-quarantine
create or replace function public.handle_community_like_change()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    if (tg_op = 'INSERT') then
        update public.community_posts
           set likes_count = likes_count + 1
         where id = new.post_id;
        return new;
    elsif (tg_op = 'DELETE') then
        update public.community_posts
           set likes_count = greatest(0, likes_count - 1)
         where id = old.post_id;
        return old;
    end if;
    return null;
end;
$$;

drop trigger if exists trg_community_like_change on public.community_likes;
create trigger trg_community_like_change
    after insert or delete on public.community_likes
    for each row execute function public.handle_community_like_change();

create or replace function public.handle_community_comment_change()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    if (tg_op = 'INSERT') then
        if (new.status = 'published') then
            update public.community_posts
               set comments_count = comments_count + 1
             where id = new.post_id;
        end if;
        return new;
    elsif (tg_op = 'DELETE') then
        if (old.status = 'published') then
            update public.community_posts
               set comments_count = greatest(0, comments_count - 1)
             where id = old.post_id;
        end if;
        return old;
    elsif (tg_op = 'UPDATE') then
        if (old.status <> new.status) then
            if (new.status = 'published') then
                update public.community_posts
                   set comments_count = comments_count + 1
                 where id = new.post_id;
            elsif (old.status = 'published') then
                update public.community_posts
                   set comments_count = greatest(0, comments_count - 1)
                 where id = new.post_id;
            end if;
        end if;
        return new;
    end if;
    return null;
end;
$$;

drop trigger if exists trg_community_comment_change on public.community_comments;
create trigger trg_community_comment_change
    after insert or update or delete on public.community_comments
    for each row execute function public.handle_community_comment_change();

create or replace function public.handle_community_report_insert()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
    new_count int;
begin
    update public.community_posts
       set reports_count = reports_count + 1
     where id = new.post_id
     returning reports_count into new_count;

    if (new_count >= 3) then
        update public.community_posts
           set status = 'quarantined',
               moderation_reason = coalesce(moderation_reason, 'Auto-quarantined after 3 community reports')
         where id = new.post_id
           and status = 'published';
    end if;
    return new;
end;
$$;

drop trigger if exists trg_community_report_insert on public.community_reports;
create trigger trg_community_report_insert
    after insert on public.community_reports
    for each row execute function public.handle_community_report_insert();

-- 7. Storage Bucket (public read; writes only via service_role Edge Functions)
insert into storage.buckets (id, name, public)
values ('community-media', 'community-media', true)
on conflict (id) do update set public = true;

drop policy if exists "community_media_public_read" on storage.objects;
create policy "community_media_public_read"
    on storage.objects for select
    using (bucket_id = 'community-media');

-- 8. Row Level Security (RLS)
alter table public.profiles enable row level security;
alter table public.community_posts enable row level security;
alter table public.community_likes enable row level security;
alter table public.community_comments enable row level security;
alter table public.community_reports enable row level security;

-- Profiles
drop policy if exists "profiles_select_all" on public.profiles;
create policy "profiles_select_all"
    on public.profiles for select
    using (true);

drop policy if exists "profiles_insert_own" on public.profiles;
create policy "profiles_insert_own"
    on public.profiles for insert
    to authenticated
    with check (auth.uid() = id);

drop policy if exists "profiles_update_own" on public.profiles;
create policy "profiles_update_own"
    on public.profiles for update
    to authenticated
    using (auth.uid() = id)
    with check (auth.uid() = id);

-- Community Posts (NO direct client insert/update/delete; must go through publish-post Edge Function)
drop policy if exists "posts_select_published" on public.community_posts;
create policy "posts_select_published"
    on public.community_posts for select
    using (status = 'published');

-- Community Comments (NO direct client insert; must go through post-comment Edge Function)
drop policy if exists "comments_select_published" on public.community_comments;
create policy "comments_select_published"
    on public.community_comments for select
    using (status = 'published');

-- Community Likes
drop policy if exists "likes_select_own" on public.community_likes;
create policy "likes_select_own"
    on public.community_likes for select
    to authenticated
    using (auth.uid() = user_id);

drop policy if exists "likes_insert_own" on public.community_likes;
create policy "likes_insert_own"
    on public.community_likes for insert
    to authenticated
    with check (auth.uid() = user_id);

drop policy if exists "likes_delete_own" on public.community_likes;
create policy "likes_delete_own"
    on public.community_likes for delete
    to authenticated
    using (auth.uid() = user_id);

-- Community Reports
drop policy if exists "reports_insert_own" on public.community_reports;
create policy "reports_insert_own"
    on public.community_reports for insert
    to authenticated
    with check (auth.uid() = reporter_id);

-- 9. Explicit table privileges (least-privilege; required on newer Supabase Postgres defaults)
grant usage on schema public to anon, authenticated, service_role;

grant select on public.profiles, public.community_posts, public.community_comments to anon, authenticated;
grant insert, update on public.profiles to authenticated;
grant select, insert, delete on public.community_likes to authenticated;
grant insert on public.community_reports to authenticated;

grant select, insert, update, delete on
    public.profiles,
    public.community_posts,
    public.community_likes,
    public.community_comments,
    public.community_reports
    to service_role;
